"""Provider verification boundary. Google validation uses Google's HTTPS tokeninfo
service for development qualification only; production activation requires a
qualified local signature-verification adapter and nonce-bound client flow.
No client claims are trusted. No proof or provider response is logged.
"""
import json
import os
import time
from urllib.parse import urlencode
from urllib.request import Request, build_opener, HTTPRedirectHandler
from urllib.error import HTTPError, URLError
from fastapi import HTTPException
from app.identity import VerifiedIdentity

class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

def google_tokeninfo(proof):
    request=Request("https://oauth2.googleapis.com/tokeninfo?"+urlencode({"id_token":proof}),
                    headers={"Accept":"application/json"})
    try:
        with build_opener(NoRedirect()).open(request,timeout=8) as response:
            data=response.read(32769)
        if len(data)>32768:raise ValueError("Oversized response")
        return json.loads(data)
    except HTTPError as exc:
        if exc.code in (400,401):raise HTTPException(401,"Provider rejected proof") from None
        raise HTTPException(503,"Provider verification unavailable") from None
    except (URLError,TimeoutError,OSError,ValueError):
        raise HTTPException(503,"Provider verification unavailable") from None

class GoogleVerifier:
    def __init__(self,audience,lookup=google_tokeninfo,clock=time.time):
        self.audience=audience
        self.lookup=lookup
        self.clock=clock
    def __call__(self,provider,proof):
        if provider!="google" or not self.audience:
            raise HTTPException(503,"Identity provider not configured")
        if len(proof)>8192 or proof.count(".")!=2:
            raise HTTPException(401,"Invalid provider proof")
        claims=self.lookup(proof)
        if not isinstance(claims,dict):raise HTTPException(401,"Invalid provider response")
        if claims.get("iss") not in {"accounts.google.com","https://accounts.google.com"} or claims.get("aud")!=self.audience:
            raise HTTPException(401,"Provider identity mismatch")
        if claims.get("azp",self.audience)!=self.audience:
            raise HTTPException(401,"Provider authorized party mismatch")
        try:
            issued=int(claims["iat"]); expires=int(claims["exp"])
        except (KeyError,ValueError,TypeError,OverflowError):
            raise HTTPException(401,"Invalid proof timestamps") from None
        now=int(self.clock())
        if issued>now+30 or issued<now-300 or expires<=now or expires<=issued or expires-issued>7200:
            raise HTTPException(401,"Expired or invalid proof")
        subject=claims.get("sub")
        if not isinstance(subject,str) or not subject.strip() or len(subject)>512:
            raise HTTPException(401,"Missing verified subject")
        return VerifiedIdentity(issuer="https://accounts.google.com",subject=subject)

def configured_verifier():
    # Explicit development-only opt-in. No production provider is activated yet.
    if os.getenv("TRIPGUARD_ENABLE_GOOGLE_TOKENINFO_DEV")!="1":return None
    audience=os.getenv("TRIPGUARD_GOOGLE_CLIENT_ID","").strip()
    return GoogleVerifier(audience) if audience else None
