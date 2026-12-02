import tempfile
import unittest
from pathlib import Path
from fastapi import FastAPI
from fastapi.testclient import TestClient
from app.identity import IdentityStore,VerifiedIdentity,ProfileUpdate
from app.records import records_router
from app.privacy import privacy_router

class PrivacyTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.now=1000
        self.identity=IdentityStore(Path(self.tmp.name)/"privacy.db",lambda:self.now)
        app=FastAPI()
        app.include_router(records_router(self.identity))
        app.include_router(privacy_router(self.identity))
        self.client=TestClient(app)
        self.addCleanup(self.client.close)
        self.a=self.account("a")
        self.b=self.account("b")
    def account(self,subject,complete=True):
        token=self.identity.exchange(VerifiedIdentity(issuer="fixture",subject=subject))["access_token"]
        if complete:self.identity.update(token,ProfileUpdate(name="Fixture",consent_version="v1"))
        return {"Authorization":"Bearer "+token}
    def vehicle(self,headers):
        r=self.client.post("/api/v2/vehicles",headers={**headers,"Idempotency-Key":"fixture-vehicle-key-0001"},json={"name":"Fixture"})
        self.assertEqual(r.status_code,201)
        return r.json()
    def erase(self,headers,confirmation="DELETE MY ACCOUNT"):
        return self.client.post("/api/v2/privacy/erase",headers=headers,json={"confirmation":confirmation})
    def test_export_requires_session(self):
        self.assertEqual(self.client.get("/api/v2/privacy/export").status_code,401)
    def test_export_isolated(self):
        a=self.vehicle(self.a)
        self.vehicle(self.b)
        r=self.client.get("/api/v2/privacy/export",headers=self.a)
        self.assertEqual(r.status_code,200)
        self.assertEqual(r.headers["cache-control"],"no-store")
        self.assertEqual([x["id"] for x in r.json()["records"]],[a["id"]])
        self.assertNotIn("access_token",r.text)
    def test_export_excludes_deleted(self):
        a=self.vehicle(self.a)
        self.assertEqual(self.client.delete("/api/v2/vehicles/"+a["id"]+"?expected_version=1",headers=self.a).status_code,200)
        self.assertEqual(self.client.get("/api/v2/privacy/export",headers=self.a).json()["records"],[])
    def test_erase_confirmation(self):
        self.assertEqual(self.erase(self.a,"wrong").status_code,422)
        self.assertEqual(self.client.get("/api/v2/privacy/export",headers=self.a).status_code,200)
    def test_erase_requires_session(self):
        self.assertEqual(self.erase({}).status_code,401)
    def test_expired_session(self):
        self.now+=900
        self.assertEqual(self.erase(self.a).status_code,401)
    def test_erase_revokes_all_sessions_and_history(self):
        self.vehicle(self.a)
        other=self.account("a")
        owner=self.identity.profile(self.a["Authorization"][7:])["id"]
        self.assertEqual(self.erase(self.a).status_code,204)
        self.assertEqual(self.client.get("/api/v2/vehicles",headers=other).status_code,401)
        with self.identity.connect() as db:
            for table in ("owned_records","owned_changes","owned_requests","sessions"):
                self.assertEqual(db.execute(f"SELECT count(*) FROM {table} WHERE account_id=?",(owner,)).fetchone()[0],0)
            self.assertIsNone(db.execute("SELECT id FROM accounts WHERE id=?",(owner,)).fetchone())
    def test_other_account_preserved(self):
        self.vehicle(self.a)
        b=self.vehicle(self.b)
        self.assertEqual(self.erase(self.a).status_code,204)
        self.assertEqual(self.client.get("/api/v2/vehicles",headers=self.b).json()["items"][0]["id"],b["id"])
    def test_active_trip_blocks_erase(self):
        a=self.vehicle(self.a)
        r=self.client.post("/api/v2/trips",headers={**self.a,"Idempotency-Key":"fixture-trip-key-0001"},json={"vehicle_id":a["id"],"origin":"A","destination":"B"})
        self.assertEqual(r.status_code,201)
        r=self.client.post("/api/v2/trips/"+r.json()["id"]+"/transition",headers=self.a,json={"expected_version":1,"state":"ACTIVE"})
        self.assertEqual(r.status_code,200)
        self.assertEqual(self.erase(self.a).status_code,409)
    def test_map_quota_cleanup(self):
        owner=self.identity.profile(self.a["Authorization"][7:])["id"]
        with self.identity.connect() as db:
            db.execute("CREATE TABLE map_quota(account_id TEXT PRIMARY KEY REFERENCES accounts(id),window_start INTEGER,attempts INTEGER)")
            db.execute("INSERT INTO map_quota VALUES(?,?,?)",(owner,1000,1))
        self.assertEqual(self.erase(self.a).status_code,204)
        with self.identity.connect() as db:
            self.assertEqual(db.execute("SELECT count(*) FROM map_quota").fetchone()[0],0)
    def test_recreated_identity_has_no_old_records(self):
        self.vehicle(self.a)
        self.assertEqual(self.erase(self.a).status_code,204)
        new=self.account("a")
        self.assertEqual(self.client.get("/api/v2/vehicles",headers=new).json()["items"],[])
