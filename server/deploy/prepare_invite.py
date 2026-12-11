"""Generate one private invitation and its provisioning SQL for the administrator."""
import hashlib
import secrets
import sys

if __name__ == "__main__":
    if not sys.stdout.isatty():
        sys.exit("请从管理员的私有终端运行，避免将邀请码写入日志。")
    code = secrets.token_hex(16)
    digest = hashlib.sha256(code.encode("ascii")).hexdigest()
    print("在应用数据库中执行下列 SQL 后，此码七天内可使用一次。")
    print("INSERT INTO registration_invites(code_hash,expires_at) VALUES "
          f"('{digest}',UTC_TIMESTAMP(3)+INTERVAL 7 DAY);")
    print("邀请码", code)
