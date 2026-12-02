"""Authenticated account privacy operations, isolated from legacy preview."""
import json
import re
from typing import Optional, Literal
from fastapi import APIRouter, Header, HTTPException, Response
from app.records import AccountRecords, StrictModel

class EraseConfirmation(StrictModel):
    confirmation: Literal["DELETE MY ACCOUNT"]

def privacy_router(identity,require_fresh=False):
    records=AccountRecords(identity)
    router=APIRouter(prefix="/api/v2/privacy")
    @router.get("/export")
    def export(authorization:Optional[str]=Header(None)):
        with records.authorized(authorization) as (db,owner):
            profile=dict(db.execute("SELECT id,issuer,subject,name,consent_version FROM accounts WHERE id=?",(owner,)).fetchone())
            # Bound the synchronous export; fail explicitly, never silently truncate.
            rows=db.execute("SELECT kind,id,version,payload FROM owned_records WHERE account_id=? AND deleted=0 ORDER BY kind,id LIMIT 10001",(owner,)).fetchall()
            if len(rows)>10000:raise HTTPException(413,"Account export exceeds synchronous limit")
            items=[{"kind":r["kind"],"id":r["id"],"version":r["version"],"value":json.loads(r["payload"])} for r in rows]
            result={"format_version":1,"profile":profile,"records":items,"scope":"Current account records only; not historical revisions, device-local data or provider records"}
            if db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='account_settings'").fetchone():
                row=db.execute("SELECT version,advance_km,ai_requested FROM account_settings WHERE account_id=?",(owner,)).fetchone()
                result["settings"]=dict(row) if row else None
                if row:result["settings"]["ai_requested"]=bool(row["ai_requested"])
                result["reminders"]=[dict(r) for r in db.execute("SELECT vehicle_id,version,service_date,insurance_date FROM account_reminders WHERE account_id=?",(owner,))]
            encoded=json.dumps(result,ensure_ascii=False,separators=(",",":")).encode("utf-8")
            if len(encoded)>8*1024*1024:raise HTTPException(413,"Account export exceeds synchronous limit")
            return Response(encoded,media_type="application/json",headers={"Cache-Control":"no-store","Content-Disposition":'attachment; filename="tripguard-account.json"'})
    @router.post("/erase",status_code=204,response_class=Response)
    def erase(payload:EraseConfirmation,authorization:Optional[str]=Header(None)):
        # All writes and revocation in the same transaction. No owner supplied by client.
        with records.authorized(authorization) as (db,owner):
            if require_fresh:
                digest=identity.digest(authorization[7:])
                if not db.execute("SELECT 1 FROM fresh_grants WHERE session_digest=? AND account_id=? AND expires>?",(digest,owner,int(identity.clock()))).fetchone():
                    raise HTTPException(403,"Fresh identity verification required")
            if records.active_trips(db,owner):raise HTTPException(409,"End active trip before account deletion")
            for table in ("owned_requests","owned_changes","owned_records","sessions"):
                db.execute(f"DELETE FROM {table} WHERE account_id=?",(owner,))
            if db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='map_quota'").fetchone():
                db.execute("DELETE FROM map_quota WHERE account_id=?",(owner,))
            for table in ("account_settings","account_reminders","fresh_challenges","fresh_grants"):
                if db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?",(table,)).fetchone():
                    db.execute(f"DELETE FROM {table} WHERE account_id=?",(owner,))
            db.execute("DELETE FROM accounts WHERE id=?",(owner,))
        return Response(status_code=204,headers={"Cache-Control":"no-store"})
    return router
