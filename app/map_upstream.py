"""Opt-in adapter to an operator-controlled, licensed routing/facility service.
The upstream contract is TripGuard normalized JSON, not a public map API.
No public demo endpoint, provider key, or network call is enabled by default.
"""
import json
import os
from urllib.parse import urlsplit
from urllib.request import Request, build_opener, HTTPRedirectHandler

class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs):
        return None

class MapUpstream:
    def __init__(self,origin,token,opener=None):
        parsed=urlsplit(origin)
        if parsed.scheme!="https" or not parsed.hostname or parsed.username or parsed.password or parsed.query or parsed.fragment or parsed.path not in ("","/") or parsed.port not in (None,443):
            raise ValueError("HTTPS origin required")
        if not token or len(token)>4096 or any(ord(c)<33 or ord(c)>126 for c in token):
            raise ValueError("Invalid upstream credential")
        self.origin=origin.rstrip("/")
        self.token=token
        self.opener=opener or build_opener(NoRedirect())
    def call(self,operation,payload):
        if operation not in ("route","facilities"):raise ValueError("Unsupported operation")
        body=json.dumps(payload.model_dump(exclude={"consent"}),separators=(",",":")).encode()
        request=Request(self.origin+"/v1/"+operation,data=body,method="POST",headers={
            "Authorization":"Bearer "+self.token,"Content-Type":"application/json","Accept":"application/json","Cache-Control":"no-store"})
        with self.opener.open(request,timeout=10) as response:
            if response.status!=200:raise ValueError("Upstream unavailable")
            raw=response.read(2097153)
            if len(raw)>2097152:raise ValueError("Upstream response too large")
            return json.loads(raw)
    def route(self,payload):return self.call("route",payload)
    def facilities(self,payload):return self.call("facilities",payload)

def configured_map_upstream():
    if os.getenv("TRIPGUARD_ENABLE_MAP_UPSTREAM")!="1":return None
    try:return MapUpstream(os.environ["TRIPGUARD_MAP_UPSTREAM_ORIGIN"],os.environ["TRIPGUARD_MAP_UPSTREAM_TOKEN"])
    except (KeyError,ValueError):return None
