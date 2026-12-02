"""Fresh proof verification, bound to an existing session and account.
Only a qualified nonce-verifying adapter may be supplied. No development tokeninfo adapter.
"""
import secrets
import re
from typing import Optional
from fastapi import APIRouter, Header, HTTPException, Request
from pydantic import Field
from app.records import AccountRecords, StrictModel
from app.identity import VerifiedIdentity

class FreshProof(StrictModel):
    challenge:str=Field(pattern=r"^[A-Za-z0-9_-]{43}$")
    provider:str=Field(min_length=1,max_length=32)
    proof:str=Field(min_length=1,max_length=8192)

def fresh_router(identity,verify=None):
    records=AccountRecords(identity)
    with identity.connect() as db:
        db.executescript("""
        CREATE TABLE IF NOT EXISTS fresh_challenges(
          digest TEXT PRIMARY KEY, session_digest TEXT NOT NULL,
          account_id TEXT NOT NULL REFERENCES accounts(id), expires INTEGER NOT NULL);
        CREATE TABLE IF NOT EXISTS fresh_grants(
          session_digest TEXT PRIMARY KEY, account_id TEXT NOT NULL REFERENCES accounts(id),
          expires INTEGER NOT NULL);
        """)
    router=APIRouter(prefix="/api/v2/identity")
    @router.post("/fresh/challenge")
    def challenge(authorization:Optional[str]=Header(None)):
        with records.authorized(authorization) as (db,owner):
            if verify is None:raise HTTPException(503,"Fresh verification not configured")
            now=int(identity.clock())
            digest=identity.digest(authorization[7:])
            nonce=secrets.token_urlsafe(32)
            db.execute("DELETE FROM fresh_challenges WHERE expires<=? OR session_digest=?",(now,digest))
            db.execute("INSERT INTO fresh_challenges VALUES(?,?,?,?)",(identity.digest(nonce),digest,owner,now+120))
            return {"challenge":nonce,"expires_at":now+120}
    @router.post("/fresh/verify")
    def verify_proof(payload:FreshProof,request:Request,authorization:Optional[str]=Header(None)):
        with records.authorized(authorization) as (db,owner):
            if verify is None:raise HTTPException(503,"Fresh verification not configured")
            digest=identity.digest(authorization[7:])
            row=db.execute("SELECT account_id FROM fresh_challenges WHERE digest=? AND session_digest=? AND account_id=? AND expires>?",(identity.digest(payload.challenge),digest,owner,int(identity.clock()))).fetchone()
            if not row:raise HTTPException(401,"Fresh challenge invalid")
            db.execute("DELETE FROM fresh_challenges WHERE digest=?",(identity.digest(payload.challenge),))
        identity.limit_exchange(request.client.host if request.client else "unknown")
        # Adapter must verify signature, issuer, audience, expiry and exact nonce.
        result=verify(payload.provider,payload.proof,payload.challenge)
        if not isinstance(result,VerifiedIdentity):raise HTTPException(401,"Fresh verification failed")
        with records.authorized(authorization) as (db,owner):
            row=db.execute("SELECT issuer,subject FROM accounts WHERE id=?",(owner,)).fetchone()
            if (row["issuer"],row["subject"])!=(result.issuer,result.subject):
                raise HTTPException(401,"Fresh identity mismatch")
            now=int(identity.clock())
            proof_digest=identity.digest(payload.provider+"\x00"+payload.proof)
            db.execute("DELETE FROM consumed_proofs WHERE expires<=?",(now,))
            if db.execute("SELECT 1 FROM consumed_proofs WHERE digest=?",(proof_digest,)).fetchone():
                raise HTTPException(409,"Verification proof already consumed")
            db.execute("INSERT INTO consumed_proofs VALUES(?,?)",(proof_digest,now+86400))
            db.execute("INSERT INTO fresh_grants VALUES(?,?,?) ON CONFLICT(session_digest) DO UPDATE SET account_id=excluded.account_id,expires=excluded.expires",(digest,owner,now+120))
            return {"verified":True,"expires_at":now+120}
    return router
