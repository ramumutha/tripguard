import tempfile
import unittest
from pathlib import Path
from fastapi import FastAPI
from fastapi.testclient import TestClient
from app.identity import IdentityStore, VerifiedIdentity, ProfileUpdate
from app.records import records_router

class RecordsTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.now=1000
        self.identity=IdentityStore(Path(self.tmp.name)/"records.db",lambda:self.now)
        self.a=self.account("a")
        self.b=self.account("b")
        app=FastAPI()
        app.include_router(records_router(self.identity))
        self.client=TestClient(app)
        self.addCleanup(self.client.close)
        self.v={"name":"Fixture vehicle","category":"CAR","fuel":"PETROL"}
        self.counter=0
    def account(self,subject,complete=True):
        token=self.identity.exchange(VerifiedIdentity(issuer="fixture",subject=subject))["access_token"]
        if complete:self.identity.update(token,ProfileUpdate(name="Fixture",consent_version="v1"))
        return {"Authorization":"Bearer "+token}
    def post(self,path,value,headers=None,key=None):
        self.counter+=1
        return self.client.post("/api/v2/"+path,json=value,headers={**(self.a if headers is None else headers),"Idempotency-Key":key or "fixture-key-"+str(self.counter).zfill(8)})
    def vehicle(self,headers=None):
        r=self.post("vehicles",self.v,headers)
        self.assertEqual(r.status_code,201)
        return r.json()
    def trip(self,v,headers=None):
        r=self.post("trips",{"vehicle_id":v["id"],"origin":"Fixture origin","destination":"Fixture destination"},headers)
        self.assertEqual(r.status_code,201)
        return r.json()
    def get(self,path,headers=None):
        return self.client.get("/api/v2/"+path,headers=self.a if headers is None else headers)
    def change(self,path,value,headers=None):
        return self.client.put("/api/v2/"+path,json=value,headers=self.a if headers is None else headers)
    def transition(self,t,state,version=1,headers=None):
        return self.post("trips/"+t["id"]+"/transition",{"expected_version":version,"state":state},headers)
    def delete(self,path,version=1,headers=None):
        return self.client.delete("/api/v2/"+path+"?expected_version="+str(version),headers=self.a if headers is None else headers)
    def test_missing_auth(self):
        self.assertEqual(self.get("vehicles",{}).status_code,401)
    def test_onboarding_required(self):
        self.assertEqual(self.get("trips",self.account("pending",False)).status_code,403)
    def test_expired_auth(self):
        self.now+=900
        self.assertEqual(self.get("sync/changes").status_code,401)
    def test_revoked_auth(self):
        self.identity.revoke(self.a["Authorization"][7:])
        self.assertEqual(self.post("vehicles",self.v).status_code,401)
    def test_vehicle_isolation(self):
        v=self.vehicle()
        self.assertEqual(self.get("vehicles",self.b).json()["items"],[])
        self.assertEqual(self.get("vehicles/"+v["id"],self.b).status_code,404)
    def test_cross_account_update_delete(self):
        v=self.vehicle()
        self.assertEqual(self.change("vehicles/"+v["id"],{"expected_version":1,"value":self.v},self.b).status_code,404)
        self.assertEqual(self.delete("vehicles/"+v["id"],headers=self.b).status_code,404)
    def test_cross_account_trip_reference(self):
        v=self.vehicle()
        self.assertEqual(self.post("trips",{"vehicle_id":v["id"],"origin":"A","destination":"B"},self.b).status_code,404)
    def test_owner_spoof_rejected(self):
        self.assertEqual(self.post("vehicles",{**self.v,"account_id":"forged"}).status_code,422)
    def test_idempotent_create(self):
        a=self.post("vehicles",self.v,key="fixture-same-key-0001")
        b=self.post("vehicles",self.v,key="fixture-same-key-0001")
        self.assertEqual(a.json(),b.json())
        self.assertEqual(len(self.get("vehicles").json()["items"]),1)
        self.assertEqual(len(self.get("sync/changes").json()["items"]),1)
    def test_idempotency_conflict(self):
        self.post("vehicles",self.v,key="fixture-same-key-0001")
        self.assertEqual(self.post("vehicles",{**self.v,"name":"Changed"},key="fixture-same-key-0001").status_code,409)
    def test_idempotency_account_scope(self):
        a=self.post("vehicles",self.v,key="fixture-same-key-0001")
        b=self.post("vehicles",self.v,self.b,key="fixture-same-key-0001")
        self.assertNotEqual(a.json()["id"],b.json()["id"])
    def test_stale_update(self):
        v=self.vehicle()
        payload={"expected_version":1,"value":{**self.v,"name":"Changed"}}
        self.assertEqual(self.change("vehicles/"+v["id"],payload).json()["version"],2)
        self.assertEqual(self.change("vehicles/"+v["id"],payload).status_code,409)
    def test_trip_lifecycle(self):
        t=self.trip(self.vehicle())
        self.assertEqual(t["state"],"PLANNED")
        self.assertEqual(self.transition(t,"ACTIVE").json()["version"],2)
        self.assertEqual(self.transition(t,"COMPLETED",2).json()["state"],"COMPLETED")
        self.assertEqual(self.transition(t,"ACTIVE",3).status_code,409)
    def test_invalid_transition(self):
        t=self.trip(self.vehicle())
        self.assertEqual(self.transition(t,"COMPLETED").status_code,409)
    def test_single_active_trip(self):
        v=self.vehicle()
        a=self.trip(v);b=self.trip(v)
        self.assertEqual(self.transition(a,"ACTIVE").status_code,200)
        self.assertEqual(self.transition(b,"ACTIVE").status_code,409)
    def test_active_trip_cannot_edit_or_delete(self):
        v=self.vehicle();t=self.trip(v)
        self.transition(t,"ACTIVE")
        self.assertEqual(self.delete("trips/"+t["id"],2).status_code,409)
        self.assertEqual(self.change("trips/"+t["id"],{"expected_version":2,"value":{"vehicle_id":v["id"],"origin":"A","destination":"B"}}).status_code,409)
    def test_referenced_vehicle_cannot_delete(self):
        v=self.vehicle();self.trip(v)
        self.assertEqual(self.delete("vehicles/"+v["id"]).status_code,409)
    def test_trip_isolation(self):
        t=self.trip(self.vehicle())
        self.assertEqual(self.get("trips/"+t["id"],self.b).status_code,404)
        self.assertEqual(self.transition(t,"ACTIVE",headers=self.b).status_code,404)
    def test_sync_isolation_and_cursor(self):
        a=self.vehicle();self.vehicle(self.b);b=self.vehicle()
        first=self.get("sync/changes?limit=1").json()
        self.assertTrue(first["has_more"])
        self.assertEqual(first["items"][0]["id"],a["id"])
        second=self.get("sync/changes?after="+str(first["next_cursor"])).json()
        self.assertEqual([x["id"] for x in second["items"]],[b["id"]])
        self.assertFalse(second["has_more"])
    def test_tombstone(self):
        v=self.vehicle()
        self.assertEqual(self.delete("vehicles/"+v["id"]).status_code,200)
        self.assertEqual(self.get("vehicles/"+v["id"]).status_code,404)
        events=self.get("sync/changes").json()["items"]
        self.assertEqual(events[-1]["operation"],"DELETE")
        self.assertEqual(events[-1]["value"],{})
        self.assertEqual(events[-1]["version"],2)
    def test_list_pagination(self):
        self.vehicle();self.vehicle()
        a=self.get("vehicles?limit=1").json()
        b=self.get("vehicles?limit=1&after="+a["next_after"]).json()
        self.assertNotEqual(a["items"][0]["id"],b["items"][0]["id"])
        self.assertIsNone(b["next_after"])
    def test_missing_idempotency_key(self):
        self.assertEqual(self.client.post("/api/v2/vehicles",json=self.v,headers=self.a).status_code,422)
    def test_planned_trip_edit_and_cancel(self):
        v=self.vehicle();t=self.trip(v)
        value={"vehicle_id":v["id"],"origin":"Updated origin","destination":"B","stops":["C"]}
        r=self.change("trips/"+t["id"],{"expected_version":1,"value":value})
        self.assertEqual(r.json()["origin"],"Updated origin")
        self.assertEqual(self.transition(t,"CANCELLED",2).json()["state"],"CANCELLED")
    def test_reopened_store_preserves_changes(self):
        self.vehicle()
        app=FastAPI();app.include_router(records_router(IdentityStore(self.identity.path,lambda:self.now)))
        with TestClient(app) as c:
            self.assertEqual(len(c.get("/api/v2/sync/changes",headers=self.a).json()["items"]),1)
