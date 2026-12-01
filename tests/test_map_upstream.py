import io
import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from fastapi import FastAPI
from fastapi.testclient import TestClient
from app.identity import IdentityStore, VerifiedIdentity, ProfileUpdate
from app.maps import maps_router, RouteRequest
from app.map_upstream import MapUpstream, configured_map_upstream

class UpstreamTests(unittest.TestCase):
    def test_disabled(self):
        with patch.dict(os.environ,{},clear=True):self.assertIsNone(configured_map_upstream())
    def test_missing_credentials(self):
        with patch.dict(os.environ,{"TRIPGUARD_ENABLE_MAP_UPSTREAM":"1"},clear=True):self.assertIsNone(configured_map_upstream())
    def test_reject_http(self):
        with self.assertRaises(ValueError):MapUpstream("http://fixture.invalid","fixture")
    def test_reject_path(self):
        with self.assertRaises(ValueError):MapUpstream("https://fixture.invalid/other","fixture")
    def test_reject_header_injection(self):
        with self.assertRaises(ValueError):MapUpstream("https://fixture.invalid","fixture\nsecret")
    def test_adapter_contract(self):
        class Response(io.BytesIO):
            status=200
        class Opener:
            def open(self,req,timeout):
                self.request=req
                return Response(b'{"source":"fixture"}')
        opener=Opener()
        upstream=MapUpstream("https://fixture.invalid","fixture-token",opener)
        self.assertEqual(upstream.route(RouteRequest(origin="A",destination="B",consent=True)),{"source":"fixture"})
        self.assertEqual(opener.request.full_url,"https://fixture.invalid/v1/route")
        self.assertNotIn("consent",json.loads(opener.request.data))
        self.assertEqual(opener.request.get_header("Authorization"),"Bearer fixture-token")

class FacilityTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();self.addCleanup(self.tmp.cleanup)
        self.identity=IdentityStore(Path(self.tmp.name)/"identity.db",lambda:1000)
        token=self.identity.exchange(VerifiedIdentity(issuer="fixture",subject="fixture"))["access_token"]
        self.identity.update(token,ProfileUpdate(name="Fixture",consent_version="v1"))
        self.headers={"Authorization":"Bearer "+token}
        self.body={"category":"FUEL","latitude":12,"longitude":77,"consent":True}
        self.item={"id":"fixture","name":"Fixture station","category":"FUEL","latitude":12.001,"longitude":77}
        self.result={"source":"fixture","obtained_at_ms":1000000,"expires_at_ms":1900000,"items":[self.item]}
    def call(self,provider,body=None,headers=None):
        app=FastAPI();app.include_router(maps_router(self.identity,facility_provider=provider))
        with TestClient(app) as client:return client.post("/api/v2/maps/facilities",json=self.body if body is None else body,headers=self.headers if headers is None else headers)
    def test_disabled(self):
        self.assertEqual(self.call(None).status_code,503)
    def test_authentication(self):
        self.assertEqual(self.call(lambda _:self.result,headers={}).status_code,401)
    def test_consent(self):
        self.assertEqual(self.call(lambda _:self.result,{**self.body,"consent":False}).status_code,403)
    def test_valid_result(self):
        r=self.call(lambda _:self.result)
        self.assertEqual(r.status_code,200)
        self.assertEqual(r.json()["items"][0]["straight_line_metres"],111)
        self.assertNotIn("open_now",r.json()["items"][0])
    def test_outside_radius(self):
        self.item["latitude"]=13
        self.assertEqual(self.call(lambda _:self.result).status_code,502)
    def test_wrong_category(self):
        self.item["category"]="GARAGE"
        self.assertEqual(self.call(lambda _:self.result).status_code,502)
    def test_duplicate(self):
        self.result["items"].append(dict(self.item))
        self.assertEqual(self.call(lambda _:self.result).status_code,502)
    def test_stale(self):
        self.result["expires_at_ms"]=1000000
        self.assertEqual(self.call(lambda _:self.result).status_code,502)
    def test_empty_results(self):
        self.result["items"]=[]
        self.assertEqual(self.call(lambda _:self.result).json()["items"],[])
    def test_quota(self):
        for _ in range(3):self.assertEqual(self.call(lambda _:self.result).status_code,200)
        self.assertEqual(self.call(lambda _:self.result).status_code,429)
