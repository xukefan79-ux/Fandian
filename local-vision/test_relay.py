"""Run with python3 -m unittest -v. No network outside the loopback interface."""
from relay import Relay, extract, payload, proof
import base64
import http.client
import json
import threading
import unittest
import uuid


class RelayChecks(unittest.TestCase):
    def setUp(self):
        self.sample = dict(recognizable=True, name="米饭", drink=False, amount=200, kcal=260,
                           protein=5.4, carbs=56.3, fat=0.6, fiber=0.8, note="确认实际份量。")

    def wrapped(self, **changes):
        return {"status": "completed", "output": [{"type": "message", "content": [
            {"type": "output_text", "text": json.dumps(dict(self.sample, **changes))}]}]}

    def test_response(self):
        self.assertEqual(extract(self.wrapped())["kcal"], 260)
        for opts in ({"recognizable": False}, {"amount": 0}, {"kcal": -1}, {"amount": 1.5},
                     {"protein": None}, {"note": ""}, {"kcal": float("inf")}, {"name": ""}):
            with self.assertRaises(ValueError):
                extract(self.wrapped(**opts))
        with self.assertRaises(ValueError):
            extract({"status": "incomplete"})

    def test_request(self):
        request = payload("AAAA", "只吃一半")
        self.assertFalse(request["store"])
        self.assertEqual(request["model"], "gpt-6-luna")
        self.assertEqual(request["reasoning"]["effort"], "none")
        self.assertTrue(request["text"]["format"]["strict"])
        self.assertEqual(request["input"][0]["content"][1]["image_url"], "data:image/jpeg;base64,AAAA")
        self.assertIn("只吃一半", request["input"][0]["content"][0]["text"])

    def test_private_route(self):
        calls = []
        def fake(image, hint):
            calls.append(hint)
            return 200, extract(self.wrapped())
        with Relay(fake, 0) as relay:
            self.assertEqual(relay.server_address[0], "127.0.0.1")
            thread = threading.Thread(target=relay.serve_forever, daemon=True)
            thread.start()
            try:
                def req(method, path, body=None, headers=None):
                    c = http.client.HTTPConnection(*relay.server_address, timeout=4)
                    c.request(method, path, body, headers or {})
                    r = c.getresponse()
                    result = r.status, r.read()
                    c.close()
                    return result
                nonce = str(uuid.uuid4())
                self.assertEqual(req("GET", "/pair/" + nonce, headers={"Origin": "https://example.org"})[0], 404)
                self.assertEqual(req("GET", "/pair/" + nonce), (200, proof(relay.pair, b"server:" + nonce.encode())))
                data = json.dumps(dict(image=base64.b64encode(b"\xff\xd8\xffTEST\xff\xd9").decode(), hint="半碗")).encode()
                self.assertEqual(req("POST", "/review", data, {"X-Nonce": nonce, "X-Proof": "bad"})[0], 403)
                self.assertEqual(calls, [])
                nonce = str(uuid.uuid4())
                req("GET", "/pair/" + nonce)
                headers = {"X-Nonce": nonce, "X-Proof": proof(relay.pair, b"client:" + nonce.encode() + b":" + data)}
                self.assertEqual(req("POST", "/review", data, headers)[0], 200)
                self.assertEqual(req("POST", "/review", data, headers)[0], 403)
                self.assertEqual(calls, ["半碗"])
            finally:
                relay.shutdown()
                thread.join()


if __name__ == "__main__":
    unittest.main()
