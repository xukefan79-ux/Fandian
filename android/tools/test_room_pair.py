"""在已安装独立测试包、分别登录两个测试账号的模拟器上验收选餐房间。"""

import argparse
import re
import subprocess
import sys
from uuid import uuid4


PACKAGE = "com.fandian.mobile.lab"
RUNNER = PACKAGE + ".test/androidx.test.runner.AndroidJUnitRunner"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("host", help="房主模拟器序列号")
    parser.add_argument("peer", help="成员模拟器序列号")
    args = parser.parse_args()
    devices = (args.host, args.peer)
    if len(set(devices)) != 2 or any(not re.fullmatch(r"emulator-\d+", d) for d in devices):
        parser.error("请选择两台不同的 Android 模拟器")

    def adb(device, *command, timeout=10):
        result = subprocess.run(
            [args.adb, "-s", device, *command], capture_output=True, text=True, timeout=timeout
        )
        if result.returncode:
            raise RuntimeError(f"{device} 执行 {command[0]} 失败，请检查连接和测试包")
        return result.stdout

    for device in devices:
        if "virtual device is running" not in adb(device, "emu", "avd", "status"):
            raise RuntimeError(f"{device} 尚未运行")
        if RUNNER not in adb(device, "shell", "pm", "list", "instrumentation"):
            raise RuntimeError(f"{device} 缺少独立版 Android 测试包")

    run = str(uuid4())

    def step(device, name, *extra):
        raw = adb(
            device, "shell", "am", "instrument", "-w", "-r",
            "-e", "class", "com.fandian.mobile.RoomFlowTest#sharedRoom",
            "-e", "roomStep", name, "-e", "roomRun", run, *extra, RUNNER, timeout=120
        )
        codes = re.findall(r"^INSTRUMENTATION_STATUS_CODE: (-?\d+)\s*$", raw, re.M)
        if codes != ["1", "0"] or "INSTRUMENTATION_CODE: -1" not in raw:
            raise RuntimeError(f"{device} 的 {name} 步骤未通过，测试状态码为 {codes}")
        print(f"通过 {device} {name}", flush=True)

    def read_host_value(key):
        return adb(args.host, "exec-out", "run-as", PACKAGE, "cat", f"cache/qa-room-{key}-{run}").strip()

    step(args.host, "create")
    code = read_host_value("code")
    if not re.fullmatch(r"[a-fA-F0-9]{16}", code):
        raise RuntimeError("无法读回房主界面展示的房间码")
    step(args.peer, "join", "-e", "roomCode", code)
    step(args.host, "hostVote")
    step(args.peer, "peerVote")
    step(args.host, "draw")
    winner = read_host_value("winner")
    if winner not in {"牛肉面", "盖浇饭"}:
        raise RuntimeError("房主界面读回的菜名不属于并列候选")
    step(args.peer, "peerResult", "-e", "roomWinner", winner)
    print(f"两端界面结果一致：{winner}")


if __name__ == "__main__":
    try:
        main()
    except (OSError, RuntimeError, subprocess.TimeoutExpired) as exc:
        # A timeout can include instrument arguments. Keep the room code out of logs.
        sys.exit("设备操作超时" if isinstance(exc, subprocess.TimeoutExpired) else str(exc))
