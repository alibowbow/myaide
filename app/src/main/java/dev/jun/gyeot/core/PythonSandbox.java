package dev.jun.gyeot.core;

/**
 * python_run and 연구실's experiments run code a model wrote, and a model can be steered by what it read (a page, a mail). The
 * prompt promises "no internet inside" (PythonTools), and this makes it true (데이터 탈취 방어): the program runs under a small
 * starter (SCRIPT) that installs Python audit hooks before its first line. A hook cannot be removed once added, so the
 * program cannot open a network socket or look up a host (socket, urllib, http, asyncio, ssl), start another program
 * (subprocess, os.system, exec, spawn, fork: curl and wget are out of reach), call into C through ctypes, write a shared
 * library or write into its own memory (/proc/self/mem). Files in its folder, numpy, scipy, sympy, pandas and matplotlib work as before. Besides,
 * LabPython runs it with the Linux's resolver and Antigravity's sign-in folder (/root/antigravity) covered by empty ones.
 * The terminal and 계산 환경 준비 (pacman) are the owner's own and keep their network. Pure Java.
 */
public final class PythonSandbox {
    private PythonSandbox() {}
    /** Where the starter lives in the Linux. */
    public static final String PATH = "/root/.gyeot/sandbox.py";
    /** What a blocked call says, to the program and so to the model reading its error. */
    public static final String BLOCKED = "들퍼레 계산 환경에서는 인터넷 연결과 다른 프로그램 실행이 막혀 있어요 (no network, no other programs in python_run)";
    public static final String SCRIPT = String.join("\n",
        "import sys, os, runpy",
        "_MSG = " + pyString(BLOCKED),
        "_EXACT = {'subprocess.Popen', 'os.system', 'os.exec', 'os.posix_spawn', 'os.spawn', 'os.fork', 'os.forkpty', 'pty.spawn',",
        "          'socket.connect', 'socket.bind', 'socket.sendto', 'socket.sendmsg', 'socket.getaddrinfo', 'socket.gethostbyname',",
        "          'socket.gethostbyname_ex', 'socket.gethostbyaddr', 'socket.getnameinfo', 'urllib.Request', 'http.client.connect',",
        "          'ftplib.connect', 'smtplib.connect', 'poplib.connect', 'imaplib.open', 'nntplib.connect', 'telnetlib.Telnet.open',",
        "          'webbrowser.open', 'ctypes.dlsym', 'ctypes.dlsym/handle', 'ctypes.call_function', 'ctypes.cdata', 'ctypes.cdata/buffer',",
        "          'ctypes.string_at', 'ctypes.wstring_at'}",
        "def _hook(event, args):",
        "    if event in _EXACT:",
        "        raise PermissionError(_MSG)",
        "    if event == 'socket.__new__':",
        "        import socket as _s",
        "        if len(args) > 1 and args[1] not in (getattr(_s, 'AF_UNIX', 1), -1):",
        "            raise PermissionError(_MSG)",
        "    elif event == 'ctypes.dlopen':",
        "        if args and args[0] is not None:",
        "            raise PermissionError(_MSG)",
        "    elif event == 'open' and args:",
        "        path = str(args[0]); mode = str(args[1]) if len(args) > 1 and args[1] is not None else 'r'",
        "        if path.startswith('/proc/') and path.endswith('/mem'):",
        "            raise PermissionError(_MSG)",
        "        if any(m in mode for m in 'wax+') and ('.so' in os.path.basename(path)):",
        "            raise PermissionError(_MSG)",
        "sys.addaudithook(_hook)",
        "if len(sys.argv) < 2:",
        "    raise SystemExit('usage: sandbox.py main.py')",
        "_main = sys.argv[1]",
        "sys.argv = sys.argv[1:]",
        "sys.path.insert(0, os.path.dirname(os.path.abspath(_main)))",
        "runpy.run_path(_main, run_name='__main__')",
        "");
    /** The shell line that runs main.py in folder (a path inside the Linux) under the starter, for at most 150 seconds. */
    public static String command(String folder, String starter) {
        return "cd " + folder + " && timeout 150 python3 -I -u " + starter + " main.py 2>&1";
    }
    private static String pyString(String text) {
        StringBuilder out = new StringBuilder("'");
        for (char ch : text.toCharArray()) {
            if (ch == '\\' || ch == '\'') out.append('\\').append(ch);
            else if (ch < 0x20) out.append(String.format("\\x%02x", (int) ch));
            else out.append(ch);
        }
        return out.append('\'').toString();
    }
}
