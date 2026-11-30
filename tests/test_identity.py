import tempfile
import unittest
from pathlib import Path
from fastapi import FastAPI, HTTPException
from fastapi.testclient import TestClient
from app.identity import IdentityStore, VerifiedIdentity, identity_router

class IdentityTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.now=1000
        self.store=IdentityStore(Path(self.tmp.name)/"identity.db",lambda:self.now)
        self.identity=VerifiedIdentity(issuer="fixture",subject="subject")
    def session(self):
        return self.store.exchange(self.identity)["access_token"]
    def client(self,verify=None):
        app=FastAPI()
        app.include_router(identity_router(self.store,verify))
        return TestClient(app)
    def test_unconfigured_fails_closed(self):
        self.assertEqual(self.client().post("/api/v2/identity/exchange",json={"provider":"google","proof":"fixture"}).status_code,503)
        with self.store.connect() as db:self.assertEqual(db.execute("SELECT count(*) FROM accounts").fetchone()[0],0)
    def test_stable_identity(self):
        self.assertEqual(self.store.profile(self.session())["id"],self.store.profile(self.session())["id"])
    def test_distinct_issuer(self):
        a=self.store.profile(self.session())["id"]
        b=self.store.profile(self.store.exchange(VerifiedIdentity(issuer="other",subject="subject"))["access_token"])["id"]
        self.assertNotEqual(a,b)
    def test_expiry(self):
        token=self.session()
        self.now+=900
        with self.assertRaises(HTTPException):self.store.profile(token)
    def test_revocation(self):
        token=self.session()
        self.store.revoke(token)
        with self.assertRaises(HTTPException):self.store.profile(token)
    def test_hash_only(self):
        token=self.session()
        with self.store.connect() as db:self.assertEqual(db.execute("SELECT digest FROM sessions").fetchone()[0],self.store.digest(token))
    def test_missing_bearer(self):
        self.assertEqual(self.client().get("/api/v2/identity/profile").status_code,401)
    def test_onboarding(self):
        token=self.session()
        c=self.client()
        headers={"Authorization":"Bearer "+token}
        self.assertTrue(c.get("/api/v2/identity/profile",headers=headers).json()["onboarding_required"])
        self.assertEqual(c.put("/api/v2/identity/profile",headers=headers,json={"name":"Fixture","consent_version":"old"}).status_code,422)
        self.assertFalse(c.put("/api/v2/identity/profile",headers=headers,json={"name":"Fixture","consent_version":"v1"}).json()["onboarding_required"])
    def test_profile_isolation(self):
        c=self.client()
        a=self.session()
        b=self.store.exchange(VerifiedIdentity(issuer="fixture",subject="other"))["access_token"]
        c.put("/api/v2/identity/profile",headers={"Authorization":"Bearer "+a},json={"name":"Fixture","consent_version":"v1"})
        self.assertIsNone(self.store.profile(b)["name"])
    def test_verified_boundary(self):
        def verifier(provider,proof):
            if proof!="fixture-proof":raise HTTPException(401,"Verification failed")
            return self.identity
        c=self.client(verifier)
        self.assertEqual(c.post("/api/v2/identity/exchange",json={"provider":"google","proof":"bad"}).status_code,401)
        self.assertEqual(c.post("/api/v2/identity/exchange",json={"provider":"google","proof":"fixture-proof"}).status_code,200)

if __name__=="__main__":unittest.main()
