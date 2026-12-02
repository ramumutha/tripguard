"""Account-owned vehicle/trip records and optimistic sync foundation.
The authenticated account is resolved inside the same SQLite transaction as
each operation. Legacy preview data is never imported.
"""
import json
import re
import secrets
from contextlib import contextmanager
from typing import Literal, Optional
from fastapi import APIRouter, Header, HTTPException, Query
from pydantic import BaseModel, ConfigDict, Field, field_validator
from app.identity import IdentityStore

class StrictModel(BaseModel):
    model_config=ConfigDict(extra="forbid",str_strip_whitespace=True)

class VehicleInput(StrictModel):
    name:str=Field(min_length=1,max_length=80)
    registration:str=Field(default="",max_length=24)
    make:str=Field(default="",max_length=80)
    model:str=Field(default="",max_length=80)
    category:Literal["CAR","MOTORCYCLE","COMMERCIAL","OTHER"]="CAR"
    fuel:Literal["PETROL","DIESEL","EV","HYBRID","CNG","OTHER"]="PETROL"

class TripInput(StrictModel):
    vehicle_id:str=Field(pattern=r"^[a-f0-9]{32}$")
    origin:str=Field(min_length=1,max_length=200)
    destination:str=Field(min_length=1,max_length=200)
    stops:list[str]=Field(default_factory=list,max_length=3)
    @field_validator("stops")
    @classmethod
    def valid_stops(cls,value):
        if any(not x.strip() or len(x.strip())>200 for x in value):
            raise ValueError("Invalid stop")
        return [x.strip() for x in value]

class VehicleChange(StrictModel):
    expected_version:int=Field(ge=1,le=2147483646)
    value:VehicleInput

class TripChange(StrictModel):
    expected_version:int=Field(ge=1,le=2147483646)
    value:TripInput

class Transition(StrictModel):
    expected_version:int=Field(ge=1,le=2147483646)
    state:Literal["ACTIVE","COMPLETED","CANCELLED"]

class DeleteRequest(StrictModel):
    expected_version:int=Field(ge=1,le=2147483646)

class AccountRecords:
    def __init__(self,identity:IdentityStore):
        self.identity=identity
        with identity.connect() as db:
            db.executescript("""
            CREATE TABLE IF NOT EXISTS owned_records(
                account_id TEXT NOT NULL REFERENCES accounts(id),
                kind TEXT NOT NULL CHECK(kind IN ('vehicle','trip')),
                id TEXT NOT NULL, version INTEGER NOT NULL,
                payload TEXT NOT NULL, deleted INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(account_id,kind,id));
            CREATE TABLE IF NOT EXISTS owned_changes(
                seq INTEGER PRIMARY KEY AUTOINCREMENT,
                account_id TEXT NOT NULL REFERENCES accounts(id),
                kind TEXT NOT NULL, record_id TEXT NOT NULL,
                version INTEGER NOT NULL, operation TEXT NOT NULL,
                payload TEXT NOT NULL);
            CREATE INDEX IF NOT EXISTS owned_changes_account_seq ON owned_changes(account_id,seq);
            CREATE TABLE IF NOT EXISTS owned_requests(
                account_id TEXT NOT NULL REFERENCES accounts(id),
                request_key TEXT NOT NULL, fingerprint TEXT NOT NULL,
                response TEXT NOT NULL, PRIMARY KEY(account_id,request_key));
            """)
    @contextmanager
    def authorized(self,authorization):
        if not authorization or not re.fullmatch(r"Bearer [A-Za-z0-9_-]{32,128}",authorization):
            raise HTTPException(401,"Bearer session required")
        with self.identity.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            row=db.execute("SELECT a.id,a.name,a.consent_version FROM accounts a JOIN sessions s ON a.id=s.account_id WHERE s.digest=? AND s.expires>?",
                (self.identity.digest(authorization[7:]),int(self.identity.clock()))).fetchone()
            if not row:raise HTTPException(401,"Invalid or expired session")
            if not row["name"] or row["consent_version"]!="v1":raise HTTPException(403,"Complete onboarding")
            yield db,row["id"]
    @staticmethod
    def encode(value):
        return json.dumps(value,sort_keys=True,separators=(",",":"),ensure_ascii=False)
    def get(self,db,owner,kind,rid):
        row=db.execute("SELECT * FROM owned_records WHERE account_id=? AND kind=? AND id=? AND deleted=0",(owner,kind,rid)).fetchone()
        if row is None:raise HTTPException(404,"Record not found")
        return self.present(row)
    @staticmethod
    def present(row):
        return {"id":row["id"],"version":row["version"],**json.loads(row["payload"])}
    def list(self,db,owner,kind,after,limit):
        rows=db.execute("SELECT * FROM owned_records WHERE account_id=? AND kind=? AND deleted=0 AND id>? ORDER BY id LIMIT ?",(owner,kind,after,limit+1)).fetchall()
        items=[self.present(row) for row in rows[:limit]]
        return {"items":items,"next_after":items[-1]["id"] if len(rows)>limit else None}
    def save(self,db,owner,kind,rid,version,payload,deleted=False):
        encoded=self.encode(payload)
        db.execute("INSERT INTO owned_records VALUES(?,?,?,?,?,?) ON CONFLICT(account_id,kind,id) DO UPDATE SET version=excluded.version,payload=excluded.payload,deleted=excluded.deleted",
                   (owner,kind,rid,version,encoded,int(deleted)))
        db.execute("INSERT INTO owned_changes(account_id,kind,record_id,version,operation,payload) VALUES(?,?,?,?,?,?)",
                   (owner,kind,rid,version,"DELETE" if deleted else "UPSERT",encoded))
        return {"id":rid,"version":version,**payload}
    def active_trips(self,db,owner,vehicle_id=None):
        rows=db.execute("SELECT payload FROM owned_records WHERE account_id=? AND kind='trip' AND deleted=0",(owner,))
        return [v for row in rows if (v:=json.loads(row[0]))["state"]=="ACTIVE" and (vehicle_id is None or v["vehicle_id"]==vehicle_id)]
    def create(self,db,owner,kind,payload,key):
        if not key or not re.fullmatch(r"[A-Za-z0-9_-]{16,128}",key):
            raise HTTPException(422,"Valid Idempotency-Key required")
        fingerprint=self.identity.digest(self.encode({"kind":kind,"payload":payload}))
        previous=db.execute("SELECT fingerprint,response FROM owned_requests WHERE account_id=? AND request_key=?",(owner,key)).fetchone()
        if previous:
            if previous["fingerprint"]!=fingerprint:raise HTTPException(409,"Idempotency key conflict")
            return json.loads(previous["response"])
        if kind=="trip":
            self.get(db,owner,"vehicle",payload["vehicle_id"])
            payload={**payload,"state":"PLANNED"}
        result=self.save(db,owner,kind,secrets.token_hex(16),1,payload)
        db.execute("INSERT INTO owned_requests VALUES(?,?,?,?)",(owner,key,fingerprint,self.encode(result)))
        return result
    def versioned(self,db,owner,kind,rid,expected):
        current=self.get(db,owner,kind,rid)
        if current["version"]!=expected:raise HTTPException(409,"Version conflict")
        return current
    def replace(self,db,owner,kind,rid,expected,payload):
        current=self.versioned(db,owner,kind,rid,expected)
        if kind=="trip":
            if current["state"]!="PLANNED":raise HTTPException(409,"Only planned trips can be edited")
            self.get(db,owner,"vehicle",payload["vehicle_id"])
            payload={**payload,"state":"PLANNED"}
        return self.save(db,owner,kind,rid,expected+1,payload)
    def transition(self,db,owner,rid,expected,state):
        current=self.versioned(db,owner,"trip",rid,expected)
        if state not in {"PLANNED":{"ACTIVE","CANCELLED"},"ACTIVE":{"COMPLETED"}}.get(current["state"],set()):
            raise HTTPException(409,"Invalid trip transition")
        if state=="ACTIVE":
            self.get(db,owner,"vehicle",current["vehicle_id"])
            if self.active_trips(db,owner):raise HTTPException(409,"Another trip is active")
        payload={k:v for k,v in current.items() if k not in {"id","version"}}
        payload["state"]=state
        payload["state_changed_at"]=int(self.identity.clock())
        return self.save(db,owner,"trip",rid,expected+1,payload)
    def delete(self,db,owner,kind,rid,expected):
        current=self.versioned(db,owner,kind,rid,expected)
        if kind=="trip" and current["state"]=="ACTIVE":raise HTTPException(409,"Active trip cannot be deleted")
        if kind=="vehicle":
            rows=db.execute("SELECT payload FROM owned_records WHERE account_id=? AND kind='trip' AND deleted=0",(owner,))
            if any(json.loads(row[0])["vehicle_id"]==rid for row in rows):
                raise HTTPException(409,"Vehicle referenced by trip")
        if kind=="vehicle" and db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='account_reminders'").fetchone():
            db.execute("DELETE FROM account_reminders WHERE account_id=? AND vehicle_id=?",(owner,rid))
        return self.save(db,owner,kind,rid,expected+1,{},True)
    def changes(self,db,owner,after,limit):
        rows=db.execute("SELECT * FROM owned_changes WHERE account_id=? AND seq>? ORDER BY seq LIMIT ?",(owner,after,limit+1)).fetchall()
        items=[{"cursor":r["seq"],"kind":r["kind"],"id":r["record_id"],"version":r["version"],"operation":r["operation"],"value":json.loads(r["payload"])} for r in rows[:limit]]
        return {"items":items,"next_cursor":items[-1]["cursor"] if items else after,"has_more":len(rows)>limit}

def records_router(identity):
    store=AccountRecords(identity)
    router=APIRouter(prefix="/api/v2")
    @router.get("/vehicles")
    def vehicles(authorization:Optional[str]=Header(None),after:str="",limit:int=Query(50,ge=1,le=100)):
        with store.authorized(authorization) as (db,owner):return store.list(db,owner,"vehicle",after,limit)
    @router.post("/vehicles",status_code=201)
    def create_vehicle(value:VehicleInput,authorization:Optional[str]=Header(None),idempotency_key:Optional[str]=Header(None)):
        with store.authorized(authorization) as (db,owner):return store.create(db,owner,"vehicle",value.model_dump(),idempotency_key)
    @router.get("/vehicles/{rid}")
    def vehicle(rid:str,authorization:Optional[str]=Header(None)):
        with store.authorized(authorization) as (db,owner):return store.get(db,owner,"vehicle",rid)
    @router.put("/vehicles/{rid}")
    def update_vehicle(rid:str,change:VehicleChange,authorization:Optional[str]=Header(None)):
        with store.authorized(authorization) as (db,owner):return store.replace(db,owner,"vehicle",rid,change.expected_version,change.value.model_dump())
    @router.delete("/vehicles/{rid}")
    def delete_vehicle(rid:str,expected_version:int=Query(...,ge=1,le=2147483646),authorization:Optional[str]=Header(None)):
        with store.authorized(authorization) as (db,owner):return store.delete(db,owner,"vehicle",rid,expected_version)
    @router.get("/trips")
    def trips(authorization:Optional[str]=Header(None),after:str="",limit:int=Query(50,ge=1,le=100)):
        with store.authorized(authorization) as (db,owner):return store.list(db,owner,"trip",after,limit)
    @router.post("/trips",status_code=201)
    def create_trip(value:TripInput,authorization:Optional[str]=Header(None),idempotency_key:Optional[str]=Header(None)):
        with store.authorized(authorization) as (db,owner):return store.create(db,owner,"trip",value.model_dump(),idempotency_key)
    @router.get("/trips/{rid}")
    def trip(rid:str,authorization:Optional[str]=Header(None)):
        with store.authorized(authorization) as (db,owner):return store.get(db,owner,"trip",rid)
    @router.put("/trips/{rid}")
    def update_trip(rid:str,change:TripChange,authorization:Optional[str]=Header(None)):
        with store.authorized(authorization) as (db,owner):return store.replace(db,owner,"trip",rid,change.expected_version,change.value.model_dump())
    @router.post("/trips/{rid}/transition")
    def transition(rid:str,change:Transition,authorization:Optional[str]=Header(None)):
        with store.authorized(authorization) as (db,owner):return store.transition(db,owner,rid,change.expected_version,change.state)
    @router.delete("/trips/{rid}")
    def delete_trip(rid:str,expected_version:int=Query(...,ge=1,le=2147483646),authorization:Optional[str]=Header(None)):
        with store.authorized(authorization) as (db,owner):return store.delete(db,owner,"trip",rid,expected_version)
    @router.get("/sync/changes")
    def changes(authorization:Optional[str]=Header(None),after:int=Query(0,ge=0,le=9223372036854775807),limit:int=Query(50,ge=1,le=100)):
        with store.authorized(authorization) as (db,owner):return store.changes(db,owner,after,limit)
    return router
