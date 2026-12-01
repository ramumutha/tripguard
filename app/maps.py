"""Fail-closed route broker. Provider injection permits fixture qualification.
No public routing service or commercial account is enabled automatically.
"""
import math
import secrets
import time
from typing import Optional, Literal
from fastapi import APIRouter, Header, HTTPException
from pydantic import Field, field_validator
from app.records import StrictModel, AccountRecords

class RouteRequest(StrictModel):
    origin:str=Field(min_length=1,max_length=200)
    destination:str=Field(min_length=1,max_length=200)
    stops:list[str]=Field(default_factory=list,max_length=3)
    avoid_tolls:bool=False
    consent:bool=False
    @field_validator("stops")
    @classmethod
    def validate_stops(cls,stops):
        if any(not s.strip() or len(s.strip())>200 for s in stops):
            raise ValueError("Invalid stop")
        return [s.strip() for s in stops]

def segment_distance(a,b):
    lat1,lon1=map(math.radians,a)
    lat2,lon2=map(math.radians,b)
    h=math.sin((lat2-lat1)/2)**2+math.cos(lat1)*math.cos(lat2)*math.sin((lon2-lon1)/2)**2
    return 12742000*math.asin(math.sqrt(max(0,min(1,h))))

def validated_route(raw,now):
    if not isinstance(raw,dict):raise ValueError("Invalid route")
    points=raw["points"]
    if not isinstance(points,list) or not 2<=len(points)<=20000:raise ValueError("Invalid geometry")
    for p in points:
        if not isinstance(p,(list,tuple)) or len(p)!=2:raise ValueError("Invalid point")
        if any(type(x) not in (int,float) or not math.isfinite(x) for x in p):raise ValueError("Invalid coordinate")
        if not -85<=p[0]<=85 or not -180<=p[1]<=180:raise ValueError("Invalid coordinate")
    if any(not 0.1<=segment_distance(a,b)<=2000 for a,b in zip(points,points[1:])):raise ValueError("Invalid segment")
    distance=raw["distance_metres"];duration=raw["duration_seconds"];source=raw["source"]
    if type(distance)!=int or not 1<=distance<=20000000:raise ValueError("Invalid distance")
    if type(duration)!=int or not 1<=duration<=2592000:raise ValueError("Invalid duration")
    if not isinstance(source,str) or not source.strip() or len(source)>80:raise ValueError("Invalid source")
    obtained=raw["obtained_at_ms"];expires=raw["expires_at_ms"]
    if type(obtained)!=int or type(expires)!=int or not 0<obtained<=now<expires or expires-obtained>900000:
        raise ValueError("Stale route")
    return {"id":secrets.token_hex(16),"source":source,"points":points,"distance_metres":distance,
            "duration_seconds":duration,"obtained_at_ms":obtained,"expires_at_ms":expires}

class FacilityRequest(StrictModel):
    category:Literal["FUEL","RESTAURANT","REST","GARAGE","HOSPITAL","CHARGING"]
    latitude:float=Field(ge=-90,le=90,allow_inf_nan=False)
    longitude:float=Field(ge=-180,le=180,allow_inf_nan=False)
    radius_metres:int=Field(default=5000,ge=100,le=20000)
    consent:bool=False

def validated_facilities(raw,payload,now):
    if not isinstance(raw,dict):raise ValueError("Invalid response")
    source=raw["source"];obtained=raw["obtained_at_ms"];expires=raw["expires_at_ms"]
    if not isinstance(source,str) or not source.strip() or len(source)>80:raise ValueError("Invalid source")
    if type(obtained)!=int or type(expires)!=int or not 0<obtained<=now<expires or expires-obtained>900000:raise ValueError("Stale facilities")
    items=raw["items"]
    if not isinstance(items,list) or len(items)>50:raise ValueError("Invalid results")
    output=[];seen=set()
    for item in items:
        id=item["id"];name=item["name"];lat=item["latitude"];lon=item["longitude"]
        if not isinstance(id,str) or not 1<=len(id)<=200 or id in seen:raise ValueError("Invalid identifier")
        if not isinstance(name,str) or not name.strip() or len(name)>200:raise ValueError("Invalid name")
        if type(lat) not in (int,float) or type(lon) not in (int,float) or not math.isfinite(lat) or not math.isfinite(lon) or not -90<=lat<=90 or not -180<=lon<=180:raise ValueError("Invalid coordinate")
        if item["category"]!=payload.category:raise ValueError("Unexpected category")
        distance=segment_distance((payload.latitude,payload.longitude),(lat,lon))
        if distance>payload.radius_metres:raise ValueError("Outside search radius")
        seen.add(id)
        output.append({"id":id,"name":name,"category":payload.category,"latitude":lat,"longitude":lon,"straight_line_metres":round(distance)})
    return {"source":source,"obtained_at_ms":obtained,"expires_at_ms":expires,"items":sorted(output,key=lambda item:item["straight_line_metres"])}

def maps_router(identity,provider=None,facility_provider=None):
    records=AccountRecords(identity)
    router=APIRouter(prefix="/api/v2/maps")
    with identity.connect() as db:
        db.execute("CREATE TABLE IF NOT EXISTS map_quota(account_id TEXT PRIMARY KEY REFERENCES accounts(id),window_start INTEGER NOT NULL,attempts INTEGER NOT NULL)")
    @router.post("/route")
    def route(payload:RouteRequest,authorization:Optional[str]=Header(None)):
        with records.authorized(authorization) as (db,owner):
            if not payload.consent:raise HTTPException(403,"Route sharing consent required")
            if payload.origin==payload.destination:raise HTTPException(422,"Distinct endpoints required")
            if provider is None:raise HTTPException(503,"Map provider not configured")
            now=int(identity.clock())
            db.execute("DELETE FROM map_quota WHERE window_start<=?",(now-60,))
            row=db.execute("SELECT attempts FROM map_quota WHERE account_id=?",(owner,)).fetchone()
            if row and row["attempts"]>=3:raise HTTPException(429,"Route request limit",headers={"Retry-After":"60"})
            db.execute("INSERT INTO map_quota VALUES(?,?,1) ON CONFLICT(account_id) DO UPDATE SET attempts=attempts+1",(owner,now))
        # Never hold the database transaction during a provider network call.
        try:
            result=provider(payload)
            if result is None:raise HTTPException(503,"Route unavailable")
            response=validated_route(result,int(identity.clock()*1000))
        except HTTPException:raise
        except Exception:raise HTTPException(502,"Invalid or unavailable map response") from None
        # Recheck session after potentially slow provider lookup.
        with records.authorized(authorization) as (_,current):
            if current!=owner:raise HTTPException(401,"Session changed")
        return response
    @router.post("/facilities")
    def facilities(payload:FacilityRequest,authorization:Optional[str]=Header(None)):
        with records.authorized(authorization) as (db,owner):
            if not payload.consent:raise HTTPException(403,"Location sharing consent required")
            if facility_provider is None:raise HTTPException(503,"Facility provider not configured")
            now=int(identity.clock())
            db.execute("DELETE FROM map_quota WHERE window_start<=?",(now-60,))
            row=db.execute("SELECT attempts FROM map_quota WHERE account_id=?",(owner,)).fetchone()
            if row and row["attempts"]>=3:raise HTTPException(429,"Route request limit",headers={"Retry-After":"60"})
            db.execute("INSERT INTO map_quota VALUES(?,?,1) ON CONFLICT(account_id) DO UPDATE SET attempts=attempts+1",(owner,now))
        try:
            raw=facility_provider(payload)
            if raw is None:raise HTTPException(503,"Facility search unavailable")
            response=validated_facilities(raw,payload,int(identity.clock()*1000))
        except HTTPException:raise
        except Exception:raise HTTPException(502,"Invalid or unavailable facility response") from None
        with records.authorized(authorization) as (_,current):
            if current!=owner:raise HTTPException(401,"Session changed")
        return response
    return router
