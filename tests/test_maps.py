import tempfile
import unittest
from pathlib import Path
from fastapi import FastAPI
from fastapi.testclient import TestClient
from app.identity import IdentityStore, VerifiedIdentity, ProfileUpdate
from app.maps import maps_router

class MapBrokerTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.now=1000
        self.identity=IdentityStore(Path(self.tmp.name)/"identity.db",lambda:self.now)
        self.token=self.identity.exchange(VerifiedIdentity(issuer="fixture",subject="fixture"))["access_token"]
        self.identity.update(self.token,ProfileUpdate(name="Fixture",consent_version="v1"))
        self.headers={"Authorization":"Bearer "+self.token}
        self.request={"origin":"Fixture A","destination":"Fixture B","consent":True}
        self.response={"source":"fixture","points":[[12.0,77.0],[12.001,77.0]],"distance_metres":120,"duration_seconds":30,"obtained_at_ms":1000000,"expires_at_ms":1900000}
        self.calls=0
    def provider(self,payload):
        self.calls+=1
        return self.response
    def call(self,provider,body=None,headers=None):
        app=FastAPI()
        app.include_router(maps_router(self.identity,provider))
        with TestClient(app) as c:
            return c.post("/api/v2/maps/route",json=self.request if body is None else body,headers=self.headers if headers is None else headers)
    def test_disabled(self):
        self.assertEqual(self.call(None).status_code,503)
    def test_unauthorized(self):
        self.assertEqual(self.call(self.provider,headers={}).status_code,401)
        self.assertEqual(self.calls,0)
    def test_consent(self):
        self.assertEqual(self.call(self.provider,{**self.request,"consent":False}).status_code,403)
        self.assertEqual(self.calls,0)
    def test_valid_route(self):
        r=self.call(self.provider)
        self.assertEqual(r.status_code,200)
        self.assertEqual(r.json()["points"],self.response["points"])
        self.assertEqual(r.json()["distance_metres"],120)
    def test_invalid_distance(self):
        self.response["distance_metres"]=0
        self.assertEqual(self.call(self.provider).status_code,502)
    def test_invalid_geometry(self):
        self.response["points"]=[[12,77],[13,77]]
        self.assertEqual(self.call(self.provider).status_code,502)
    def test_stale_route(self):
        self.response["expires_at_ms"]=1000000
        self.assertEqual(self.call(self.provider).status_code,502)
    def test_unavailable(self):
        self.assertEqual(self.call(lambda _:None).status_code,503)
    def test_distinct_endpoints(self):
        self.assertEqual(self.call(self.provider,{**self.request,"destination":"Fixture A"}).status_code,422)
    def test_quota(self):
        for _ in range(3):self.assertEqual(self.call(self.provider).status_code,200)
        self.assertEqual(self.call(self.provider).status_code,429)
        self.assertEqual(self.calls,3)
    def test_revocation_during_lookup(self):
        def revoke(_):
            self.identity.revoke(self.token)
            return self.response
        self.assertEqual(self.call(revoke).status_code,401)
    def test_excess_stops(self):
        self.assertEqual(self.call(self.provider,{**self.request,"stops":["a","b","c","d"]}).status_code,422)
