import pathlib
import tempfile
import unittest
from unittest.mock import patch
from urllib.error import HTTPError

import fetch_repdb_assets as assets


class Response:
    def __enter__(self):
        return self
    def __exit__(self, *_):
        return False
    def read(self):
        return b"RIFF1234WEBPpayload"


class FetchRepdbTest(unittest.TestCase):
    path = "images/flat/ab-wheel-rollout-start.webp"

    def test_transient_503_retries_and_writes_verified_file(self):
        with tempfile.TemporaryDirectory() as d, \
             patch.object(assets.urllib.request, "urlopen", side_effect=[
                 HTTPError("https://example.test", 503, "busy", {"Retry-After": "15"}, None),
                 Response(),
             ]) as request, patch.object(assets.time, "sleep") as sleep:
            assets.fetch(self.path, pathlib.Path(d))
            self.assertEqual(request.call_count, 2)
            self.assertGreaterEqual(sleep.call_args.args[0], 15)
            self.assertEqual((pathlib.Path(d) / pathlib.Path(self.path).name).read_bytes(), Response().read())

    def test_nontransient_error_is_not_retried(self):
        with tempfile.TemporaryDirectory() as d, \
             patch.object(assets.urllib.request, "urlopen", side_effect=HTTPError("https://example.test", 404, "missing", {}, None)) as request, \
             patch.object(assets.time, "sleep") as sleep:
            with self.assertRaises(HTTPError):
                assets.fetch(self.path, pathlib.Path(d))
            request.assert_called_once()
            sleep.assert_not_called()
            self.assertEqual(list(pathlib.Path(d).iterdir()), [])

    def test_transient_retries_are_bounded_and_fail_closed(self):
        with tempfile.TemporaryDirectory() as d, \
             patch.object(assets.urllib.request, "urlopen", side_effect=HTTPError("https://example.test", 503, "busy", {}, None)) as request, \
             patch.object(assets.time, "sleep") as sleep:
            with self.assertRaises(HTTPError):
                assets.fetch(self.path, pathlib.Path(d))
            self.assertEqual(request.call_count, assets.MAX_ATTEMPTS)
            self.assertEqual(sleep.call_count, assets.MAX_ATTEMPTS - 1)
            self.assertEqual(list(pathlib.Path(d).iterdir()), [])
