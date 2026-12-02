import tempfile
import unittest
from pathlib import Path
from fastapi import FastAPI
from fastapi.testclient import TestClient
from app.identity import IdentityStore,VerifiedIdentity,ProfileUpdate
from app.fresh_identity import fresh_router
from app.privacy import privacy_router

class FreshIdentityTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.now=1000
        self.store=IdentityStore(Path(self.tmp.name)/"fresh.db",lambda:self.now)
        self.a=self.account("a")
        self.b=self.account("b")
        app=FastAPI()
        app.include_router(fresh_router(self.store,lambda provider,proof,nonce:VerifiedIdentity(issuer="fixture",subject=proof)))
        app.include_router(privacy_router(self.store,require_fresh=True))
        self.client=TestClient(app)
        self.addCleanup(self.client.close)
    def account(self,subject):
        token=self.store.exchange(VerifiedIdentity(issuer="fixture",subject=subject))["access_token"]
        self.store.update(token,ProfileUpdate(name="Fixture",consent_version="v1"))
        return {"Authorization":"Bearer "+token}
    def challenge(self,headers):
        r=self.client.post("/api/v2/identity/fresh/challenge",headers=headers)
        self.assertEqual(r.status_code,200)
        return r.json()["challenge"]
    def verify(self,nonce,headers,proof="a"):
        return self.client.post("/api/v2/identity/fresh/verify",headers=headers,json={"challenge":nonce,"provider":"google","proof":proof})
    def erase(self,headers):
        return self.client.post("/api/v2/privacy/erase",headers=headers,json={"confirmation":"DELETE MY ACCOUNT"})
    def test_no_fresh_grant(self):
        self.assertEqual(self.erase(self.a).status_code,403)
    def test_fresh_allows_erase(self):
        self.assertEqual(self.verify(self.challenge(self.a),self.a).status_code,200)
        self.assertEqual(self.erase(self.a).status_code,204)
    def test_foreign_challenge(self):
        self.assertEqual(self.verify(self.challenge(self.a),self.b).status_code,401)
    def test_foreign_identity(self):
        self.assertEqual(self.verify(self.challenge(self.a),self.a,"b").status_code,401)
        self.assertEqual(self.erase(self.a).status_code,403)
    def test_challenge_expired(self):
        nonce=self.challenge(self.a)
        self.now+=120
        self.assertEqual(self.verify(nonce,self.a).status_code,401)
    def test_grant_expired(self):
        self.assertEqual(self.verify(self.challenge(self.a),self.a).status_code,200)
        self.now+=120
        self.assertEqual(self.erase(self.a).status_code,403)
    def test_grant_session_bound(self):
        self.assertEqual(self.verify(self.challenge(self.a),self.a).status_code,200)
        self.assertEqual(self.erase(self.account("a")).status_code,403)
    def test_challenge_single_use(self):
        nonce=self.challenge(self.a)
        self.assertEqual(self.verify(nonce,self.a).status_code,200)
        self.assertEqual(self.verify(nonce,self.a).status_code,401)
    def test_unconfigured_fails_closed(self):
        app=FastAPI()
        app.include_router(fresh_router(self.store))
        with TestClient(app) as client:
            self.assertEqual(client.post("/api/v2/identity/fresh/challenge",headers=self.a).status_code,503)
