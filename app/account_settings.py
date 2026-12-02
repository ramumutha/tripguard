"""Versioned, owner-bound account preferences and vehicle reminder dates."""
from datetime import date
from typing import Optional, Literal
from fastapi import APIRouter, Header, HTTPException
from pydantic import Field, field_validator
from app.records import AccountRecords, StrictModel

class SettingsChange(StrictModel):
    expected_version:int=Field(ge=0,le=2147483646,strict=True)
    advance_km:Literal[3,5,10]
    ai_requested:bool=Field(strict=True)

class ReminderChange(StrictModel):
    expected_version:int=Field(ge=0,le=2147483646,strict=True)
    service_date:str=Field(default="",max_length=10)
    insurance_date:str=Field(default="",max_length=10)
    @field_validator("service_date","insurance_date")
    @classmethod
    def iso_date(cls,value):
        if value and date.fromisoformat(value).isoformat()!=value:
            raise ValueError("Use YYYY-MM-DD")
        return value

def settings_router(identity):
    records=AccountRecords(identity)
    with identity.connect() as db:
        db.executescript("""
        CREATE TABLE IF NOT EXISTS account_settings(
          account_id TEXT PRIMARY KEY REFERENCES accounts(id),
          version INTEGER NOT NULL, advance_km INTEGER NOT NULL, ai_requested INTEGER NOT NULL);
        CREATE TABLE IF NOT EXISTS account_reminders(
          account_id TEXT NOT NULL REFERENCES accounts(id), vehicle_id TEXT NOT NULL,
          version INTEGER NOT NULL, service_date TEXT NOT NULL, insurance_date TEXT NOT NULL,
          PRIMARY KEY(account_id,vehicle_id));
        """)
    router=APIRouter(prefix="/api/v2")
    def read_settings(db,owner):
        row=db.execute("SELECT version,advance_km,ai_requested FROM account_settings WHERE account_id=?",(owner,)).fetchone()
        return {"version":row["version"],"advance_km":row["advance_km"],"ai_requested":bool(row["ai_requested"])} if row else {"version":0,"advance_km":5,"ai_requested":False}
    def read_reminder(db,owner,vehicle):
        records.get(db,owner,"vehicle",vehicle)
        row=db.execute("SELECT version,service_date,insurance_date FROM account_reminders WHERE account_id=? AND vehicle_id=?",(owner,vehicle)).fetchone()
        return dict(row) if row else {"version":0,"service_date":"","insurance_date":""}
    @router.get("/settings")
    def get_settings(authorization:Optional[str]=Header(None)):
        with records.authorized(authorization) as (db,owner):
            return read_settings(db,owner)
    @router.put("/settings")
    def put_settings(change:SettingsChange,authorization:Optional[str]=Header(None)):
        with records.authorized(authorization) as (db,owner):
            if read_settings(db,owner)["version"]!=change.expected_version:raise HTTPException(409,"Settings version conflict")
            db.execute("INSERT INTO account_settings VALUES(?,?,?,?) ON CONFLICT(account_id) DO UPDATE SET version=excluded.version,advance_km=excluded.advance_km,ai_requested=excluded.ai_requested",(owner,change.expected_version+1,change.advance_km,int(change.ai_requested)))
            return read_settings(db,owner)
    @router.get("/vehicles/{vehicle}/reminders")
    def get_reminder(vehicle:str,authorization:Optional[str]=Header(None)):
        with records.authorized(authorization) as (db,owner):
            return read_reminder(db,owner,vehicle)
    @router.put("/vehicles/{vehicle}/reminders")
    def put_reminder(vehicle:str,change:ReminderChange,authorization:Optional[str]=Header(None)):
        with records.authorized(authorization) as (db,owner):
            if read_reminder(db,owner,vehicle)["version"]!=change.expected_version:raise HTTPException(409,"Reminder version conflict")
            db.execute("INSERT INTO account_reminders VALUES(?,?,?,?,?) ON CONFLICT(account_id,vehicle_id) DO UPDATE SET version=excluded.version,service_date=excluded.service_date,insurance_date=excluded.insurance_date",(owner,vehicle,change.expected_version+1,change.service_date,change.insurance_date))
            return read_reminder(db,owner,vehicle)
    return router
