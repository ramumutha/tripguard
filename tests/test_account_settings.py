import tempfile
import unittest
from pathlib import Path
from fastapi import FastAPI
from fastapi.testclient import TestClient
from app.identity import IdentityStore,VerifiedIdentity,ProfileUpdate
from app.records import records_router
from app.privacy import privacy_router
from app.account_settings import settings_router

class AccountSettingsTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.identity=IdentityStore(Path(self.tmp.name)/"settings.db",lambda:1000)
        app=FastAPI()
        app.include_router(records_router(self.identity))
        app.include_router(privacy_router(self.identity))
        app.include_router(settings_router(self.identity))
        self.client=TestClient(app)
        self.addCleanup(self.client.close)
        self.a=self.account("a")
        self.b=self.account("b")
    def account(self,subject):
        token=self.identity.exchange(VerifiedIdentity(issuer="fixture",subject=subject))["access_token"]
        self.identity.update(token,ProfileUpdate(name="Fixture",consent_version="v1"))
        return {"Authorization":"Bearer "+token}
    def vehicle(self):
        response=self.client.post("/api/v2/vehicles",headers={**self.a,"Idempotency-Key":"fixture-vehicle-0001"},json={"name":"Fixture"})
        self.assertEqual(response.status_code,201)
        return "/api/v2/vehicles/"+response.json()["id"]
    def put(self,path,value,headers=None):
        return self.client.put(path,json=value,headers=self.a if headers is None else headers)
    def get(self,path,headers=None):
        return self.client.get(path,headers=self.a if headers is None else headers)
    def test_settings_default(self):
        self.assertEqual(self.get("/api/v2/settings").json(),{"version":0,"advance_km":5,"ai_requested":False})
    def test_settings_version_conflict(self):
        value={"expected_version":0,"advance_km":10,"ai_requested":True}
        self.assertEqual(self.put("/api/v2/settings",value).json()["version"],1)
        self.assertEqual(self.put("/api/v2/settings",value).status_code,409)
    def test_settings_isolation(self):
        self.put("/api/v2/settings",{"expected_version":0,"advance_km":10,"ai_requested":True})
        self.assertEqual(self.get("/api/v2/settings",self.b).json()["advance_km"],5)
    def test_settings_auth(self):
        self.assertEqual(self.get("/api/v2/settings",{}).status_code,401)
    def test_invalid_preference(self):
        self.assertEqual(self.put("/api/v2/settings",{"expected_version":0,"advance_km":7,"ai_requested":True}).status_code,422)
    def test_reminder_round_trip(self):
        path=self.vehicle()+"/reminders"
        value={"expected_version":0,"service_date":"2027-01-01","insurance_date":"2027-02-01"}
        self.assertEqual(self.put(path,value).status_code,200)
        self.assertEqual(self.get(path).json()["insurance_date"],"2027-02-01")
        self.assertEqual(self.put(path,value).status_code,409)
    def test_reminder_isolation(self):
        path=self.vehicle()+"/reminders"
        self.assertEqual(self.get(path,self.b).status_code,404)
        self.assertEqual(self.put(path,{"expected_version":0},self.b).status_code,404)
    def test_invalid_date(self):
        self.assertEqual(self.put(self.vehicle()+"/reminders",{"expected_version":0,"service_date":"2027-02-30"}).status_code,422)
    def test_vehicle_delete_removes_reminders(self):
        path=self.vehicle()
        self.put(path+"/reminders",{"expected_version":0,"service_date":"2027-01-01"})
        self.assertEqual(self.client.delete(path+"?expected_version=1",headers=self.a).status_code,200)
        self.assertEqual(self.get(path+"/reminders").status_code,404)
        self.assertEqual(self.get("/api/v2/privacy/export").json()["reminders"],[])
    def test_export_erase_settings(self):
        self.put("/api/v2/settings",{"expected_version":0,"advance_km":3,"ai_requested":True})
        self.put(self.vehicle()+"/reminders",{"expected_version":0,"service_date":"2027-01-01"})
        exported=self.get("/api/v2/privacy/export").json()
        self.assertEqual(exported["settings"]["advance_km"],3)
        self.assertEqual(len(exported["reminders"]),1)
        self.assertEqual(self.client.post("/api/v2/privacy/erase",headers=self.a,json={"confirmation":"DELETE MY ACCOUNT"}).status_code,204)
        with self.identity.connect() as db:
            self.assertEqual(db.execute("SELECT count(*) FROM account_settings").fetchone()[0],0)
            self.assertEqual(db.execute("SELECT count(*) FROM account_reminders").fetchone()[0],0)
