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

    def test_replay_rejected(self):
        c=self.client(lambda p,t:self.identity)
        payload={"provider":"google","proof":"fixture-once"}
        self.assertEqual(c.post("/api/v2/identity/exchange",json=payload).status_code,200)
        self.assertEqual(c.post("/api/v2/identity/exchange",json=payload).status_code,409)
    def test_replay_persists_after_store_reopen(self):
        proof=self.store.digest("fixture-proof")
        self.store.exchange(self.identity,proof)
        reopened=IdentityStore(self.store.path,lambda:self.now)
        with self.assertRaises(HTTPException) as err:
            reopened.exchange(self.identity,proof)
        self.assertEqual(err.exception.status_code,409)
    def test_rate_limit_and_window_reset(self):
        def denied(provider,proof):raise HTTPException(401,"Invalid")
        c=self.client(denied)
        for i in range(5):
            self.assertEqual(c.post("/api/v2/identity/exchange",json={"provider":"google","proof":str(i)}).status_code,401)
        self.assertEqual(c.post("/api/v2/identity/exchange",json={"provider":"google","proof":"again"}).status_code,429)
        self.now+=60
        self.assertEqual(c.post("/api/v2/identity/exchange",json={"provider":"google","proof":"again"}).status_code,401)
    def test_forwarded_header_does_not_bypass_limit(self):
        for i in range(5):self.store.limit_exchange("testclient")
        c=self.client(lambda p,t:self.identity)
        self.assertEqual(c.post("/api/v2/identity/exchange",headers={"X-Forwarded-For":"192.0.2.1"},json={"provider":"google","proof":"fixture"}).status_code,429)
    def test_distinct_proof_same_verified_account(self):
        c=self.client(lambda p,t:self.identity)
        a=c.post("/api/v2/identity/exchange",json={"provider":"google","proof":"one"}).json()
        b=c.post("/api/v2/identity/exchange",json={"provider":"google","proof":"two"}).json()
        self.assertEqual(self.store.profile(a["access_token"])["id"],self.store.profile(b["access_token"])["id"])
    def test_invalid_provider_does_not_create_account(self):
        c=self.client(lambda p,t:self.identity)
        self.assertEqual(c.post("/api/v2/identity/exchange",json={"provider":"unknown","proof":"fixture"}).status_code,400)
        with self.store.connect() as db:self.assertEqual(db.execute("SELECT count(*) FROM accounts").fetchone()[0],0)
    def test_logout_api_revokes_session(self):
        token=self.session()
        c=self.client()
        headers={"Authorization":"Bearer "+token}
        result=c.post("/api/v2/identity/logout",headers=headers)
        self.assertEqual(result.status_code,204)
        self.assertEqual(result.content,b"")
        self.assertEqual(c.get("/api/v2/identity/profile",headers=headers).status_code,401)

if __name__=="__main__":unittest.main()
