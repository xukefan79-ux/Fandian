"""Run against the loopback-only 1.5 QA service with an existing synthetic account."""
import smoke


def main():
    smoke.server = "http://127.0.0.1:18094"
    account, peer = smoke.enter(), smoke.enter()
    profile = "/api/profile"
    path = profile + "/person"
    original = smoke.api("GET", profile, token=account)
    original_person = original.get("person")
    candidate = dict(age=23, heightCm=167, weightKg=64, sex="MALE", activity="LOW")
    if candidate == original_person:
        candidate["weightKg"] = 65
    change = dict(expected=original_person, person=candidate, confirmed=True)
    try:
        other_settings = dict(original, budgetCents=(original["budgetCents"]+100)%99900)
        smoke.api("PUT", profile, other_settings, peer)
        smoke.api("PUT", path, dict(change,confirmed=False), account, expected=400)
        smoke.api("PUT", path, dict(change,person=dict(candidate,weightKg=2500)), account, expected=400)
        saved = smoke.api("PUT", path, change, account)
        assert saved == dict(other_settings,person=candidate)
        assert smoke.api("PUT", path, change, peer) == saved
        stale = dict(change,person=dict(candidate,age=24))
        smoke.api("PUT", path, stale, peer, expected=409)
        assert smoke.api("GET", profile, token=peer) == saved
        smoke.api("PUT", path, change, expected=401)
    finally:
        smoke.api("PUT", profile, original, account)
        assert smoke.api("GET", profile, token=peer) == original
        for token in (account,peer):
            smoke.api("POST","/api/auth/logout",token=token,expected=204)
    print("PASS: explicit confirmation, validation, preserve peer budget, replay, stale version, readback, authentication and QA restoration")


if __name__ == "__main__":
    main()
