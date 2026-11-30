import unittest
from unittest.mock import patch
from fastapi import HTTPException
from app.providers import GoogleVerifier, configured_verifier

class ProviderTests(unittest.TestCase):
    def setUp(self):
        self.claims={"iss":"accounts.google.com","aud":"fixture-client","sub":"fixture-subject","iat":"990","exp":"1200"}
    def verify(self,changes=None,provider="google",proof="a.b.c"):
        claims=dict(self.claims)
        claims.update(changes or {})
        return GoogleVerifier("fixture-client",lambda _:claims,lambda:1000)(provider,proof)
    def reject(self,changes,code=401):
        with self.assertRaises(HTTPException) as err:self.verify(changes)
        self.assertEqual(err.exception.status_code,code)
    def test_verified_subject(self):
        identity=self.verify({"email":"not-used@example.invalid"})
        self.assertEqual(identity.subject,"fixture-subject")
        self.assertEqual(identity.issuer,"https://accounts.google.com")
    def test_wrong_issuer(self):self.reject({"iss":"https://wrong.invalid"})
    def test_wrong_audience(self):self.reject({"aud":"wrong"})
    def test_wrong_authorized_party(self):self.reject({"azp":"wrong"})
    def test_expired(self):self.reject({"exp":"1000"})
    def test_future_issued(self):self.reject({"iat":"1031"})
    def test_stale_issued(self):self.reject({"iat":"699"})
    def test_missing_subject(self):self.reject({"sub":None})
    def test_bad_time(self):self.reject({"iat":"invalid"})
    def test_unsupported_provider(self):
        with self.assertRaises(HTTPException) as err:self.verify(provider="mobile")
        self.assertEqual(err.exception.status_code,503)
    def test_malformed_token(self):
        with self.assertRaises(HTTPException):self.verify(proof="not-token")
    def test_disabled_by_default(self):
        with patch.dict("os.environ",{"TRIPGUARD_GOOGLE_CLIENT_ID":"fixture-client"},clear=True):
            self.assertIsNone(configured_verifier())
    def test_missing_configuration(self):
        with patch.dict("os.environ",{"TRIPGUARD_ENABLE_GOOGLE_TOKENINFO_DEV":"1"},clear=True):
            self.assertIsNone(configured_verifier())
    def test_explicit_development_configuration(self):
        with patch.dict("os.environ",{"TRIPGUARD_ENABLE_GOOGLE_TOKENINFO_DEV":"1","TRIPGUARD_GOOGLE_CLIENT_ID":"fixture-client"},clear=True):
            self.assertIsInstance(configured_verifier(),GoogleVerifier)
