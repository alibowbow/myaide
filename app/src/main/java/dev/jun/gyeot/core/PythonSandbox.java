package dev.jun.gyeot.core;

/**
 * python_run and 연구실's experiments run code a model wrote, and a model can be steered by what it read (a page, a mail). The
 * prompt promises "no internet inside" (PythonTools), and this makes it true (데이터 탈취 방어): the program runs under a small
 * starter (SCRIPT) that, before the program's first line,
 *  - asks the kernel (seccomp, kept by every process the program forks) to refuse starting any program (execve), making any
 *    socket but a local AF_UNIX one, io_uring and ptrace: CPython's _posixsubprocess.fork_exec raises no audit event, so a
 *    program it started (/bin/sh, curl, a python without hooks) went out to a raw IP address (검토). Where the phone does not
 *    let a process set this, the hooks below still stand;
 *  - takes fork_exec out of _posixsubprocess and installs Python audit hooks, which cannot be removed once added: no network
 *    socket or host lookup (socket, urllib, http, asyncio, ssl), no other program (subprocess, os.system, exec, spawn, fork),
 *    no ctypes call into C, no native module but Python's own (a library written, renamed or loaded by ExtensionFileLoader from
 *    the folder ran outside the hooks), no writing into Python's own folders, a .so or /proc/self/mem.
 * Files in its folder, numpy, scipy, sympy, pandas and matplotlib work as before (python -B: no .pyc is written). Besides,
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
        "import sys, os, re, runpy",
        "_MSG = " + pyString(BLOCKED),
        "def _seal():",
        "    # The kernel's own fence (seccomp), set before the program's first line and kept by every process it starts: no",
        "    # program can be started (execve), no internet socket made (only local AF_UNIX ones), no io_uring, no ptrace.",
        "    # Where the phone does not allow it, the audit hooks below still stand.",
        "    try:",
        "        import ctypes",
        "        arch = {'x86_64': (0xC000003E, (59, 322, 101, 310, 311, 425), 41, True),",
        "                'aarch64': (0xC00000B7, (221, 281, 117, 270, 271, 425), 198, False)}.get(os.uname().machine)",
        "        if arch is None:",
        "            return False",
        "        audit, denied, sock, x32 = arch",
        "        LD, JEQ, JGE, RET, ALLOW, DENY = 0x20, 0x15, 0x35, 0x06, 0x7fff0000, 0x00050000 | 13",
        "        prog = [(LD, 0, 0, 4), (JEQ, 1, 0, audit), (RET, 0, 0, DENY), (LD, 0, 0, 0)]",
        "        if x32:",
        "            prog += [(JGE, 0, 1, 0x40000000), (RET, 0, 0, DENY)]",
        "        for nr in denied:",
        "            prog += [(JEQ, 0, 1, nr), (RET, 0, 0, DENY)]",
        "        prog += [(JEQ, 1, 0, sock), (RET, 0, 0, ALLOW), (LD, 0, 0, 16), (JEQ, 0, 1, 1), (RET, 0, 0, ALLOW), (RET, 0, 0, DENY)]",
        "        class F(ctypes.Structure):",
        "            _fields_ = [('code', ctypes.c_ushort), ('jt', ctypes.c_ubyte), ('jf', ctypes.c_ubyte), ('k', ctypes.c_uint32)]",
        "        class P(ctypes.Structure):",
        "            _fields_ = [('len', ctypes.c_ushort), ('filter', ctypes.POINTER(F))]",
        "        rows = (F * len(prog))(*[F(*p) for p in prog])",
        "        fprog = P(len(prog), ctypes.cast(rows, ctypes.POINTER(F)))",
        "        libc = ctypes.CDLL(None, use_errno=True)",
        "        libc.prctl.argtypes = [ctypes.c_int, ctypes.c_ulong, ctypes.c_void_p, ctypes.c_ulong, ctypes.c_ulong]",
        "        if libc.prctl(38, 1, None, 0, 0) != 0:",
        "            return False",
        "        return libc.prctl(22, 2, ctypes.cast(ctypes.byref(fprog), ctypes.c_void_p), 0, 0) == 0",
        "    except Exception:",
        "        return False",
        "_seal()",
        "def _refuse(*args, **kwargs):",
        "    raise PermissionError(_MSG)",
        "try:",
        "    import _posixsubprocess",
        "    _posixsubprocess.fork_exec = _refuse",
        "except Exception:",
        "    pass",
        "_ROOTS = tuple(os.path.normpath(os.path.abspath(p)) + os.sep for p in sys.path if isinstance(p, str) and p and os.path.isabs(p))",
        "_WRITE = os.O_WRONLY | os.O_RDWR | os.O_APPEND | os.O_CREAT | os.O_TRUNC",
        "def _where(path):",
        "    try:",
        "        if isinstance(path, int):",
        "            return ''",
        "        return os.path.normpath(os.path.abspath(os.fsdecode(path)))",
        "    except Exception:",
        "        return ''",
        "def _guarded(path):",
        "    p = _where(path)",
        "    return bool(p) and (re.search(r'\\.so(?:\\.|$)', os.path.basename(p)) is not None or (p + os.sep).startswith(_ROOTS))",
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
        "    elif event == 'import':",
        "        # Native code only from Python's own folders (a library written here and loaded would run outside these hooks),",
        "        # and never a fresh copy of the module that starts programs.",
        "        if args and args[0] == '_posixsubprocess':",
        "            raise PermissionError(_MSG)",
        "        if len(args) > 1 and args[1] is not None and not (_where(args[1]) + os.sep).startswith(_ROOTS):",
        "            raise PermissionError(_MSG)",
        "    elif event == 'open' and args:",
        "        path = args[0]",
        "        if isinstance(path, (str, bytes)) and os.fsdecode(path).startswith('/proc/') and os.fsdecode(path).endswith('/mem'):",
        "            raise PermissionError(_MSG)",
        "        mode = args[1] if len(args) > 1 else None",
        "        flags = args[2] if len(args) > 2 and isinstance(args[2], int) else 0",
        "        writes = (isinstance(mode, str) and any(m in mode for m in 'wax+')) or bool(flags & _WRITE)",
        "        if writes and _guarded(path):",
        "            raise PermissionError(_MSG)",
        "    elif event in ('os.rename', 'os.link', 'os.symlink') and len(args) > 1:",
        "        if _guarded(args[1]) or (_where(args[0]) + os.sep).startswith(_ROOTS):",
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
        return "cd " + folder + " && timeout 150 python3 -I -B -u " + starter + " main.py 2>&1";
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
