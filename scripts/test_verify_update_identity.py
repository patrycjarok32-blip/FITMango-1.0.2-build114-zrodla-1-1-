import unittest
from verify_update_identity import STABLE_PACKAGE, parse_identity, verify_update

CERT = "a1" * 32
SIGNATURE = f"Signer #1 certificate SHA-256 digest: {CERT}\nSigner #1 certificate SHA-1 digest: 1234\n"
BADGING = "package: name='com.example' versionCode='10832' versionName='1.7.0'\n"


class UpdateIdentityTest(unittest.TestCase):
    def test_exact_certificate_and_increasing_version(self):
        self.assertEqual(verify_update(SIGNATURE, BADGING, ":".join(["A1"] * 32), 10832, 125),
                         ("com.example", 10832, CERT))

    def test_different_certificate_or_missing_pin_rejected(self):
        for cert in ("b2" * 32, ""):
            with self.subTest(cert=cert), self.assertRaises(ValueError):
                verify_update(SIGNATURE, BADGING, cert, 10832, 125)

    def test_same_version_or_wrong_expected_version_rejected(self):
        for expected, installed in ((10832, 10832), (10832, 10833), (10831, 125), (10832, 0)):
            with self.subTest(expected=expected, installed=installed), self.assertRaises(ValueError):
                verify_update(SIGNATURE, BADGING, CERT, expected, installed)

    def test_wrong_package_ambiguous_or_missing_signer_rejected(self):
        for signature, badging in ((SIGNATURE, BADGING.replace("com.example", "com.other")),
                                   (SIGNATURE + "Signer #2 certificate SHA-256 digest: " + CERT, BADGING),
                                   ("", BADGING)):
            with self.assertRaises(ValueError):
                parse_identity(signature, badging)

    def test_stable_track_has_a_distinct_and_pinned_package(self):
        stable_badging = BADGING.replace("com.example", STABLE_PACKAGE)
        self.assertEqual(verify_update(SIGNATURE, stable_badging, CERT, 10832, 10000, STABLE_PACKAGE),
                         (STABLE_PACKAGE, 10832, CERT))
        with self.assertRaises(ValueError):
            verify_update(SIGNATURE, BADGING, CERT, 10832, 10000, STABLE_PACKAGE)
        with self.assertRaises(ValueError):
            parse_identity(SIGNATURE, stable_badging)

    def test_stable_track_rejects_different_key_and_non_increasing_version(self):
        stable_badging = BADGING.replace("com.example", STABLE_PACKAGE)
        with self.assertRaises(ValueError):
            verify_update(SIGNATURE, stable_badging, "b2" * 32, 10832, 10000, STABLE_PACKAGE)
        with self.assertRaises(ValueError):
            verify_update(SIGNATURE, stable_badging, CERT, 10832, 10832, STABLE_PACKAGE)
