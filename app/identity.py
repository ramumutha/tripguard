"""Isolated v2 identity boundary. No client-supplied identity is trusted."""
from contextlib import contextmanager
import hashlib
import secrets
import sqlite3
import time
from pathlib import Path
from typing import Callable, Optional
from fastapi import APIRouter, Header, HTTPException, Response
from pydantic import BaseModel, Field

class VerifiedIdentity(BaseModel):
    issuer: str = Field(min_length=1,max_length=512)
    subject: str = Field(min_length=1,max_length=512)

class Exchange(BaseModel):
    provider: str = Field(min_length=1,max_length=32)
    proof: str = Field(min_length=1,max_length=8192)

class ProfileUpdate(BaseModel):
    name: str = Field(min_length=1,max_length=80)
    consent_version: str = Field(min_length=1,max_length=32)

class IdentityStore:
    def __init__(self,path:Path,clock:Callable[[],float]=time.time):
        self.path=path
        self.clock=clock
        path.parent.mkdir(parents=True,exist_ok=True)
        with self.connect() as db:
            db.executescript("""
            CREATE TABLE IF NOT EXISTS accounts(
              id TEXT PRIMARY KEY, issuer TEXT NOT NULL, subject TEXT NOT NULL,
              name TEXT, consent_version TEXT, UNIQUE(issuer,subject));
            CREATE TABLE IF NOT EXISTS sessions(
              digest TEXT PRIMARY KEY, account_id TEXT NOT NULL REFERENCES accounts(id),
              expires INTEGER NOT NULL);
            """)
    @contextmanager
    def connect(self):
        db=sqlite3.connect(self.path,timeout=10)
        try:
            db.execute("PRAGMA foreign_keys=ON")
            db.row_factory=sqlite3.Row
            with db:
                yield db
        finally:
            db.close()
    @staticmethod
    def digest(token):
        return hashlib.sha256(token.encode()).hexdigest()
    def exchange(self,identity:VerifiedIdentity):
        token=secrets.token_urlsafe(32)
        expires=int(self.clock())+900
        with self.connect() as db:
            db.execute("INSERT OR IGNORE INTO accounts(id,issuer,subject) VALUES(?,?,?)",(secrets.token_hex(16),identity.issuer,identity.subject))
            row=db.execute("SELECT id FROM accounts WHERE issuer=? AND subject=?",(identity.issuer,identity.subject)).fetchone()
            db.execute("DELETE FROM sessions WHERE expires<=?",(int(self.clock()),))
            db.execute("INSERT INTO sessions VALUES(?,?,?)",(self.digest(token),row["id"],expires))
        return {"access_token":token,"token_type":"bearer","expires_at":expires}
    def profile(self,token):
        with self.connect() as db:
            row=db.execute("SELECT a.id,a.name,a.consent_version FROM accounts a JOIN sessions s ON a.id=s.account_id WHERE s.digest=? AND s.expires>?",(self.digest(token),int(self.clock()))).fetchone()
        if not row: raise HTTPException(401,"Invalid or expired session")
        result=dict(row)
        result["onboarding_required"]=not(result["name"] and result["consent_version"]=="v1")
        return result
    def update(self,token,payload):
        if not payload.name.strip() or payload.consent_version!="v1":raise HTTPException(422,"Current consent and nonblank name required")
        with self.connect() as db:
            row=db.execute("SELECT account_id FROM sessions WHERE digest=? AND expires>?",(self.digest(token),int(self.clock()))).fetchone()
            if not row:raise HTTPException(401,"Invalid or expired session")
            db.execute("UPDATE accounts SET name=?,consent_version=? WHERE id=?",(payload.name.strip(),payload.consent_version,row["account_id"]))
        return self.profile(token)
    def revoke(self,token):
        with self.connect() as db:db.execute("DELETE FROM sessions WHERE digest=?",(self.digest(token),))

def identity_router(store:IdentityStore,verify:Optional[Callable[[str,str],VerifiedIdentity]]=None):
    router=APIRouter(prefix="/api/v2/identity")
    def bearer(value):
        if not value or not value.startswith("Bearer ") or not 32<=len(value[7:])<=128:raise HTTPException(401,"Bearer session required")
        return value[7:]
    @router.post("/exchange")
    def exchange(payload:Exchange):
        if verify is None:raise HTTPException(503,"Identity provider not configured")
        if payload.provider not in {"mobile","email","google","linkedin","facebook"}:raise HTTPException(400,"Unsupported provider")
        identity=verify(payload.provider,payload.proof)
        if not isinstance(identity,VerifiedIdentity) or not identity.issuer.strip() or not identity.subject.strip():raise HTTPException(401,"Verification failed")
        return store.exchange(identity)
    @router.get("/profile")
    def profile(authorization:Optional[str]=Header(default=None)):
        return store.profile(bearer(authorization))
    @router.put("/profile")
    def update(payload:ProfileUpdate,authorization:Optional[str]=Header(default=None)):
        return store.update(bearer(authorization),payload)
    @router.post("/logout",status_code=204,response_class=Response)
    def logout(authorization:Optional[str]=Header(default=None)):
        store.revoke(bearer(authorization))
        return Response(status_code=204)
    return router
