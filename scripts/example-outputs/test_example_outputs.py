"""Unit tests for scripts/example_outputs.py -- no Docker, no network, temp directories only.

    python3 -B -m unittest discover -s scripts/example-outputs -p 'test_*.py'

The sandbox itself (network, filesystem, stdin, limits) is tested by `example_outputs.py
selftest`, which needs Docker and the pinned image.
"""
import hashlib
import io
import json
import subprocess
import sys
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from unittest import mock

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import example_outputs as eo  # noqa: E402

MANIFEST_HEADER = eo.MANIFEST_HEADER
HELLO = 'class {name} {{\n    public static void main(String[] args) {{\n        System.out.println("{text}");\n    }}\n}}\n'


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def flags_of(source: str) -> list:
    return eo.contract_flags(source)


def snapshot(root: Path) -> dict:
    return {str(p.relative_to(root)): p.read_bytes() for p in sorted(root.rglob("*")) if p.is_file()}


class Sandbox(unittest.TestCase):
    """Points every path in the module at a throwaway project tree."""

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        paths = {
            "ROOT": self.root,
            "EXAMPLES": self.root / "src/main/resources/examples",
            "CONTENT": self.root / "src/main/resources/content",
            "OUT_ROOT": self.root / ".example-outputs",
            "WORK": self.root / ".example-outputs/work",
            "STAGING": self.root / ".example-outputs/staging",
            "MANIFEST": self.root / "scripts/example-outputs/manifest.tsv",
        }
        for name, value in paths.items():
            patcher = mock.patch.object(eo, name, value)
            patcher.start()
            self.addCleanup(patcher.stop)
        self.addCleanup(self.tmp.cleanup)
        eo.MANIFEST.parent.mkdir(parents=True)
        eo.MANIFEST.write_text(MANIFEST_HEADER + "\n", encoding="utf-8")
        eo.OUT_ROOT.mkdir(parents=True)

    def java(self, slug, name, source=None, text="hi"):
        path = eo.EXAMPLES / slug / f"{name}.java"
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source if source is not None else HELLO.format(name=name, text=text), encoding="utf-8")
        return path

    def lesson(self, slug, tr=None, en=None):
        for lang, body in (("tr", tr), ("en", en)):
            if body is not None:
                path = eo.CONTENT / lang / f"{slug}.md"
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(body, encoding="utf-8")

    def generated(self, slug, name, stdout: bytes):
        """A GENERATED record plus its staged .out, as generate_one would leave them."""
        java = self.java(slug, name) if not (eo.EXAMPLES / slug / f"{name}.java").exists() \
            else eo.EXAMPLES / slug / f"{name}.java"
        staged = eo.STAGING / slug / f"{name}.out"
        staged.parent.mkdir(parents=True, exist_ok=True)
        staged.write_bytes(stdout)
        return {"slug": slug, "name": name, "java": str(java.relative_to(self.root)),
                "java_sha256": sha(java.read_bytes()), "flags": [], "status": "GENERATED",
                "runs": [{"variant": "base-1", "exit": 0, "timed_out": False, "truncated": False,
                          "stdout_sha256": sha(stdout), "stdout": stdout.decode(), "stderr": ""}],
                "out": str(staged.relative_to(self.root)), "out_sha256": sha(stdout),
                "out_matches_raw_stdout": True, "jdk": {"image": eo.IMAGE, "version": "test"}}

    def results(self, *records):
        (eo.OUT_ROOT / "results.json").write_text(json.dumps(list(records)), encoding="utf-8")

    def sheet(self, *rows, header=eo.REVIEW_HEADER):
        path = eo.OUT_ROOT / "review.tsv"
        path.write_text("\n".join([header, *rows]) + "\n", encoding="utf-8")
        return path

    def abort(self, func, *args):
        """Runs a command expected to abort; returns its message."""
        with self.assertRaises(SystemExit) as ctx, redirect_stdout(io.StringIO()):
            func(*args)
        return str(ctx.exception.code)


# --- contract flags -------------------------------------------------------------------

class ContractFlagTest(unittest.TestCase):

    def test_stdin_is_blocking_but_in_memory_scanner_is_not(self):
        self.assertIn("stdin", flags_of("Scanner sc = new Scanner(System.in);"))
        self.assertIn("stdin", flags_of("var line = System.console().readLine();"))
        self.assertIn("stdin", flags_of("new BufferedReader(new InputStreamReader(System.in))"))
        self.assertNotIn("stdin", flags_of('Scanner sc = new Scanner("1,2,3").useDelimiter(",");'))
        self.assertNotIn("stdin", flags_of("System.out.println(x); System.err.println(y);"))
        self.assertIn("stdin", eo.BLOCKING_FLAGS)

    def test_network_processes_and_environment_are_blocking(self):
        for source in ['new Socket("example.com", 80)', 'HttpClient.newHttpClient()', 'url.openStream()',
                       'url.openConnection()', 'System.getenv("HOME")', 'new ProcessBuilder("ls")',
                       'Runtime.getRuntime().exec("ls")', 'ProcessHandle.current().pid()',
                       'InetAddress.getLocalHost()']:
            self.assertIn("external-io", flags_of(source), source)
        self.assertIn("external-io", eo.BLOCKING_FLAGS)
        self.assertNotIn("external-io", flags_of('Files.readString(Path.of("a.txt"))'))

    def test_reflection_member_order_is_blocking_single_lookups_are_not(self):
        for call in ["getDeclaredFields()", "getFields()", "getDeclaredMethods()", "getMethods()",
                     "getDeclaredConstructors()", "getConstructors()", "getAnnotations()",
                     "getDeclaredAnnotations()", "getDeclaredClasses()"]:
            self.assertIn("reflection-order", flags_of(f"for (var m : type.{call}) {{}}"), call)
        for call in ['getDeclaredField("name")', 'getMethod("run")', "getRecordComponents()",
                     "getEnumConstants()", "getSimpleName()", "getInterfaces()"]:
            self.assertNotIn("reflection-order", flags_of(f"type.{call};"), call)

    def test_default_locale_zone_and_environment_are_blocking(self):
        for source in ["ZoneId.systemDefault()", "TimeZone.getDefault()", "Locale.getDefault()",
                       "Clock.systemDefaultZone()", "Charset.defaultCharset()", 'System.getProperty("user.dir")',
                       "Runtime.version()", "DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)"]:
            self.assertIn("default-env", flags_of(source), source)
        for source in ['ZoneId.of("Europe/Istanbul")', "Locale.US", 'DateTimeFormatter.ofPattern("yyyy")',
                       "LocalDate.of(2024, 1, 1)"]:
            self.assertNotIn("default-env", flags_of(source), source)

    def test_main_args_is_informational_and_only_for_mains_own_parameter(self):
        reads = "class A { public static void main(String[] args) { String n = args.length > 0 ? args[0] : \"x\"; } }"
        self.assertIn(eo.MAIN_ARGS_FLAG, flags_of(reads))
        self.assertNotIn(eo.MAIN_ARGS_FLAG, eo.BLOCKING_FLAGS)
        varargs = "class A { static void main(String... input) { System.out.println(input.length); } }"
        self.assertIn(eo.MAIN_ARGS_FLAG, flags_of(varargs))
        # A local variable called args in another method (reflection/SimpleContainer.java).
        other_method = ("class A { public static void main(String[] args) { System.out.println(1); }\n"
                        "  Object make() { Object[] args = new Object[2]; args[0] = 1; return args; } }")
        self.assertNotIn(eo.MAIN_ARGS_FLAG, flags_of(other_method))
        in_comment = 'class A { public static void main(String[] args) { // args[0] would fail\n System.out.println("args"); } }'
        self.assertNotIn(eo.MAIN_ARGS_FLAG, flags_of(in_comment))

    def test_fail_fast_is_informational(self):
        self.assertIn("fail-fast", flags_of("} catch (ConcurrentModificationException e) {"))
        self.assertNotIn("fail-fast", eo.BLOCKING_FLAGS)
        self.assertNotIn("fail-fast", flags_of("for (String s : list) { System.out.println(s); }"))
        self.assertIn("best-effort", eo.RISK_NOTES["fail-fast"])

    def test_the_four_published_examples_hit_no_new_flag(self):
        examples = Path(__file__).resolve().parents[2] / "src/main/resources/examples"
        for spec in ["primitive-parallel-streams/IntStreamCreationExample",
                     "primitive-parallel-streams/BoxingMapToIntExample",
                     "built-in-functional-interfaces/FunctionExample", "collectors/JoiningExample"]:
            flags = flags_of((examples / f"{spec}.java").read_text(encoding="utf-8"))
            self.assertFalse(eo.BLOCKING_FLAGS.intersection(flags), spec)


def file_program(body: str, imports: str = "import java.nio.file.*;\n") -> str:
    return imports + "class F {\n    public static void main(String[] args) throws Exception {\n" + body + "\n    }\n}\n"


class FileAccessFlagTest(unittest.TestCase):
    """Files the program creates by relative name are allowed (every run starts in a fresh, empty
    working directory); whatever that assumption cannot fix stays blocking."""

    def blocking(self, source):
        return eo.blocking_flags(flags_of(source))

    def test_relative_file_access_is_informational(self):
        for source in ['new FileWriter("a.txt")', 'new FileReader("a.txt")', 'new FileInputStream(f)',
                       'new FileOutputStream("x")', 'new RandomAccessFile("x", "r")', 'new File("x")',
                       'Files.readAllLines(p)', 'Path.of("a.txt")', 'Paths.get("a")',
                       'import java.nio.file.Path;', 'FileSystems.getDefault().getPath("a")',
                       'new PrintWriter("out.txt")', 'new PrintStream("out.txt")']:
            self.assertIn("local-file", flags_of(source), source)
            self.assertEqual(self.blocking(source), [], source)
        self.assertNotIn("local-file", eo.BLOCKING_FLAGS)
        self.assertIn("empty working directory", eo.RISK_NOTES["local-file"])

    def test_file_names_only_in_text_or_comments_are_no_file_access(self):
        for source in ['new StringReader("x")', 'new StringWriter()', 'new PrintWriter(System.out)',
                       'Profile profile = new Profile();', 'String fileName = "a.txt";',
                       'System.out.println("Files.readString(path) returns a String");',
                       '// Path.of("a.txt") would create a Path\nint x = 1;']:
            self.assertNotIn("local-file", flags_of(source), source)

    def test_paths_that_leave_the_working_directory_are_blocking(self):
        for literal in ['"/etc/hosts"', '"/tmp/x.txt"', r'"C:\\data\\x.txt"', '"D:/x.txt"', r'"\\\\server\\share"',
                        '"~/notes.txt"', '"../x.txt"', '"a/../../b.txt"', r'"..\\x.txt"', '".."']:
            source = file_program(f"        Files.readString(Path.of({literal}));")
            self.assertIn("cwd-path", self.blocking(source), literal)
        resolved = file_program('        Path p = Path.of("a").resolve("..");')
        self.assertIn("cwd-path", self.blocking(resolved))
        joined = file_program('        Path p = Path.of("data", "..", "x.txt");')
        self.assertIn("cwd-path", self.blocking(joined))

    def test_relative_paths_inside_the_working_directory_are_not_blocking(self):
        for literal in ['"a.txt"', '"demo-output/copy.txt"', '"./x.txt"', '"demo..txt"', '"data.d/x"']:
            source = file_program(f"        Files.readString(Path.of({literal}));\n"
                                  '        System.out.println("Loading... done");')
            self.assertEqual(self.blocking(source), [], literal)

    def test_an_absolute_looking_literal_without_file_access_or_in_a_comment_is_not_a_path(self):
        self.assertNotIn("cwd-path", flags_of('System.out.println("GET /en/topics/arrays");'))
        commented = file_program('        // Files.readString(Path.of("/etc/hosts")) would read the host\n'
                                 '        Files.readString(Path.of("a.txt"));')
        self.assertEqual(self.blocking(commented), [])

    def test_text_that_depends_on_where_it_runs_is_blocking(self):
        for call in ["path.toAbsolutePath()", "path.toRealPath()", "file.getAbsolutePath()",
                     "file.getAbsoluteFile()", "file.getCanonicalPath()", "file.getCanonicalFile()",
                     "File.listRoots()", "FileSystems.getDefault().getRootDirectories()"]:
            self.assertIn("cwd-path", self.blocking(file_program(f"        var x = {call};")), call)

    def test_random_temp_file_names_are_blocking(self):
        for call in ['Files.createTempFile("x", ".txt")', 'Files.createTempDirectory("d")',
                     'File.createTempFile("x", ".txt")']:
            self.assertIn("temp-file", self.blocking(file_program(f"        var t = {call};")), call)

    def test_unsorted_directory_listings_are_blocking(self):
        for body in ['Files.list(Path.of("d")).forEach(System.out::println);',
                     'Files.walk(Path.of("d")).map(Path::toString).forEach(System.out::println);',
                     'Files.find(Path.of("d"), 2, (p, a) -> true).toList();',
                     'try (var s = Files.list(Path.of("d"))) { s.forEach(System.out::println); }',
                     'try (var s = Files.walk(Path.of("d"))) { s.filter(Files::isRegularFile).sorted().toList(); }',
                     'print(Files.list(Path.of("d")));',
                     'try (var ds = Files.newDirectoryStream(Path.of("d"))) { ds.forEach(System.out::println); }',
                     'for (File f : new File("d").listFiles()) { System.out.println(f); }',
                     'File dir = new File("d"); String[] names = dir.list();']:
            source = file_program("        " + body, "import java.io.File;\nimport java.nio.file.*;\n")
            self.assertIn("directory-order", self.blocking(source), body)

    def test_a_listing_sorted_before_anything_else_is_not_blocking(self):
        for body in ['Files.walk(Path.of("d")).sorted().forEach(System.out::println);',
                     'Files.list(Path.of("d")).sorted(Comparator.reverseOrder()).toList();',
                     'try (var paths = Files.walk(Path.of("d"))) {\n'
                     '            paths.sorted(Comparator.reverseOrder()).forEach(p -> System.out.println(p));\n'
                     '        }']:
            source = file_program("        " + body, "import java.nio.file.*;\nimport java.util.Comparator;\n")
            self.assertNotIn("directory-order", flags_of(source), body)
        lines = file_program('        Files.lines(Path.of("a.txt")).forEach(System.out::println);')
        self.assertNotIn("directory-order", flags_of(lines))

    def test_file_metadata_is_blocking(self):
        for call in ['Files.getLastModifiedTime(p)', 'Files.readAttributes(p, BasicFileAttributes.class)',
                     'Files.getAttribute(p, "size")', 'Files.getOwner(p)', 'Files.getPosixFilePermissions(p)',
                     'Files.probeContentType(p)', 'Files.isHidden(p)', 'Files.isWritable(p)',
                     'Files.isReadable(p)', 'Files.getFileStore(p)', 'file.lastModified()', 'file.canWrite()',
                     'file.getFreeSpace()']:
            self.assertIn("file-metadata", self.blocking(file_program(f"        var x = {call};")), call)
        size = file_program('        long n = Files.size(Path.of("a.txt")); boolean e = Files.exists(Path.of("a"));')
        self.assertEqual(self.blocking(size), [])

    def test_optional_specific_file_exceptions_are_blocking(self):
        for exception in ["NoSuchFileException", "FileAlreadyExistsException", "DirectoryNotEmptyException",
                          "NotDirectoryException", "AccessDeniedException"]:
            source = file_program(f'        try {{ Files.readString(Path.of("a")); }} catch ({exception} e) {{ }}')
            self.assertIn("optional-file-exception", self.blocking(source), exception)
        instance = file_program('        try { Files.delete(Path.of("a")); }\n'
                                '        catch (IOException e) { System.out.println(e instanceof NoSuchFileException); }')
        self.assertIn("optional-file-exception", self.blocking(instance))

    def test_specified_exceptions_and_names_in_text_are_not_blocking(self):
        specified = file_program('        try { new FileReader("a.txt"); }\n'
                                 '        catch (FileNotFoundException e) { System.out.println("missing"); }',
                                 "import java.io.*;\n")
        self.assertEqual(self.blocking(specified), [])
        self.assertEqual(self.blocking(file_program(
            '        Files.writeString(Path.of("a.txt"), "x");\n'
            '        // a NoSuchFileException would be thrown here if the file were missing\n'
            '        System.out.println("no NoSuchFileException here");')), [])

    def test_platform_line_separator_is_informational(self):
        for body in ["writer.newLine();", 'Files.write(Path.of("a.txt"), List.of("x", "y"));',
                     "String nl = System.lineSeparator();"]:
            flags = flags_of(file_program("        " + body))
            self.assertIn("line-separator", flags, body)
            self.assertEqual(eo.blocking_flags(flags), [], body)
        self.assertIn('"\\n"', eo.RISK_NOTES["line-separator"])
        for body in ['System.out.printf("%d%n", 1);', 'System.out.println("x");',
                     'Files.writeString(Path.of("a.txt"), "x\\ny");']:
            self.assertNotIn("line-separator", flags_of(file_program("        " + body)), body)

    def test_deleting_moving_or_replacing_files_is_informational(self):
        for body in ['Files.delete(p);', 'Files.deleteIfExists(p);', 'Files.move(a, b);',
                     'Files.copy(a, b, StandardCopyOption.REPLACE_EXISTING);',
                     'File f = new File("a.txt"); f.delete();', 'new File("a.txt").deleteOnExit();']:
            flags = flags_of(file_program("        " + body, "import java.io.File;\nimport java.nio.file.*;\n"))
            self.assertIn("deletes-files", flags, body)
            self.assertEqual(eo.blocking_flags(flags), [], body)
        self.assertNotIn("deletes-files", flags_of("        restClient.delete().uri(\"/x\").retrieve();"))

    def test_the_lessons_affected_examples(self):
        def verdict(spec):
            return eo.describe(spec).split()[0:2]

        runnable = ["file-reading/BufferedReaderExample", "file-reading/FileReadingStreamAndCountExample",
                    "file-reading/SearchWordInFileExample", "file-reading/ReadFileAsStringExample",
                    "file-writing/WriteStringExample", "file-writing/AppendToFileExample",
                    "file-writing/WriteLinesExample", "file-writing/BufferedWriterExample",
                    "file-writing/WriteCsvExample"]
        for spec in runnable:
            flags = eo.precheck(*spec.split("/"))["flags"]
            self.assertEqual(eo.blocking_flags(flags), [], spec)
            self.assertIn("local-file", flags, spec)
        for spec in ["file-writing/WriteLinesExample", "file-writing/BufferedWriterExample"]:
            self.assertIn("line-separator", eo.precheck(*spec.split("/"))["flags"], spec)
        blocked = {"file-reading/PathAndFilesBasicsExample": ["cwd-path"],  # prints toAbsolutePath()
                   "file-reading/FileReadingExceptionHandlingExample": ["optional-file-exception"],
                   "file-writing/CopyAndDirectoryExample": ["optional-file-exception"],
                   "scanner/ScannerFileExample": ["temp-file"]}
        for spec, expected in blocked.items():
            self.assertEqual(eo.blocking_flags(eo.precheck(*spec.split("/"))["flags"]), expected, spec)
        # CopyAndDirectoryExample sorts its Files.walk() before deleting: not directory-order.
        self.assertNotIn("directory-order", eo.precheck("file-writing", "CopyAndDirectoryExample")["flags"])

    def test_no_published_example_is_blocked_by_the_file_flags(self):
        manifest = Path(__file__).resolve().parent / "manifest.tsv"
        examples = Path(__file__).resolve().parents[2] / "src/main/resources/examples"
        for line in manifest.read_text(encoding="utf-8").splitlines()[1:]:
            slug, name = line.split("\t")[:2]
            java_file = examples / slug / f"{name}.java"
            data = java_file.read_bytes()
            # A blocking flag is acceptable only through the tool's own pinned waiver
            # (CONTRACT_WAIVERS: slug + name + path + sha256); any byte change brings it back.
            flags = eo.apply_waiver(slug, name, str(java_file.relative_to(eo.ROOT)), data,
                                    flags_of(data.decode("utf-8")))
            self.assertEqual(eo.blocking_flags(flags), [], f"{slug}/{name}")


class SandboxWorkdirTest(unittest.TestCase):
    """The run container: a fresh tmpfs /tmp is the working directory and the only writable
    place; the classes are mounted read-only outside it."""

    def test_run_mounts_only_the_classes_read_only_and_works_in_tmp(self):
        captured = {}

        def fake_run_container(args, command, timeout_s, name):
            captured["args"], captured["command"] = args, command
            return {"exit": 0, "stdout": b"", "stderr": b"", "timed_out": False}

        with mock.patch.object(eo, "run_container", fake_run_container):
            eo.run_variant("Main", Path("/host/work/x/classes"), "2", [])
        args = captured["args"]
        self.assertEqual(args[args.index("--workdir") + 1], "/tmp")
        self.assertIn("--read-only", args)
        self.assertRegex(args[args.index("--tmpfs") + 1], r"^/tmp:rw,")
        mounts = [args[i + 1] for i, a in enumerate(args) if a == "-v"]
        self.assertEqual(mounts, ["/host/work/x/classes:/classes:ro"])
        self.assertEqual(captured["command"][captured["command"].index("-cp") + 1], "/classes")

    def test_every_variant_runs_in_its_own_container_with_no_shared_writable_mount(self):
        calls = []

        def fake_run_container(args, command, timeout_s, name):
            calls.append((name, args))
            return {"exit": 0, "stdout": b"hi\n", "stderr": b"", "timed_out": False}

        with mock.patch.object(eo, "run_container", fake_run_container):
            for label, cpus, extra in eo.VARIANTS:
                eo.run_variant("Main", Path("/host/work/x/classes"), cpus, extra)
        names = [name for name, _ in calls]
        self.assertEqual(len(names), len(eo.VARIANTS))
        self.assertEqual(len(set(names)), len(names))  # a new container (and so a new tmpfs) each time
        for _, args in calls:
            self.assertIn("--rm", args)
            self.assertRegex(args[args.index("--tmpfs") + 1], r"^/tmp:")
            self.assertEqual([args[i + 1] for i, a in enumerate(args) if a == "-v"],
                             ["/host/work/x/classes:/classes:ro"])

    def test_selftest_runs_the_workdir_probe_in_every_variant(self):
        probe = (eo.SELFTEST_SOURCES / "WorkdirProbe.java").read_text(encoding="utf-8")
        self.assertIn("StandardOpenOption.APPEND", probe)
        compiled, ran = [], []

        def fake_compile(java_file, work_dir, companions=()):
            compiled.append(java_file.stem)
            return {"exit": 0, "timed_out": False, "stdout": b"", "stderr": b"", "classes": work_dir / "classes"}

        def fake_run(main_class, classes, cpus, extra_props):
            ran.append((main_class, cpus, tuple(extra_props)))
            if main_class == "IdentityHashProbe":
                return identity_hash_run(extra_props)
            text = {"NetworkProbe": "network: blocked", "FilesystemProbe": "filesystem: ok",
                    "WorkdirProbe": "workdir: ok", "IdentityProbe": "identity: ok",
                    "ThreadLimitProbe": "threads: limited", "StdinProbe": "stdin: empty"}.get(main_class, "")
            return {"exit": 0 if text else 1, "timed_out": main_class == "InfiniteLoopProbe",
                    "truncated": main_class == "FloodProbe", "stdout": text.encode(), "stderr": b""}

        patches = {"compile_example": fake_compile, "run_variant": fake_run, "verify_image": lambda: "jdk",
                   "cleanup_leftover_containers": lambda: None}
        with mock.patch.multiple(eo, **patches), \
                mock.patch.object(subprocess, "run", return_value=subprocess.CompletedProcess([], 0, "", "")), \
                redirect_stdout(io.StringIO()) as out, self.assertRaises(SystemExit) as ctx:
            eo.cmd_selftest()
        self.assertEqual(ctx.exception.code, 0, out.getvalue())
        self.assertEqual(compiled.count("WorkdirProbe"), 1)
        self.assertEqual([r for r in ran if r[0] == "WorkdirProbe"],
                         [("WorkdirProbe", cpus, tuple(extra)) for _, cpus, extra in eo.VARIANTS])
        self.assertEqual(out.getvalue().count("PASS WorkdirProbe ["), len(eo.VARIANTS))
        self.assertEqual(out.getvalue().count("PASS IdentityHashProbe"), 3, out.getvalue())


BASE_HASH_LINE = "identity-hash: mode=unavailable distinct=16 allOne=false text=Object@<hash> consistent=true"
VARIANT_HASH_LINE = "identity-hash: mode=2 distinct=1 allOne=true text=Object@1 consistent=true"


def identity_hash_run(extra_props, supported=True, honoured=True):
    """What the real JVM printed for IdentityHashProbe (2026-11-05, pinned image)."""
    if not extra_props:
        return {"exit": 0, "timed_out": False, "truncated": False, "stdout": BASE_HASH_LINE.encode(), "stderr": b""}
    if not supported:
        return {"exit": 1, "timed_out": False, "truncated": False, "stdout": b"",
                "stderr": b"Unrecognized VM option 'hashCode=2'\nError: Could not create the Java Virtual Machine."}
    line = VARIANT_HASH_LINE if honoured else BASE_HASH_LINE.replace("mode=unavailable", "mode=9")
    return {"exit": 0, "timed_out": False, "truncated": False, "stdout": line.encode(), "stderr": b""}


class IdentityHashSelftestTest(unittest.TestCase):

    def run_check(self, fake_run, variants=None):
        compiled = {"exit": 0, "timed_out": False, "stdout": b"", "stderr": b"", "classes": Path("/x/classes")}
        with mock.patch.object(eo, "compile_example", return_value=compiled), \
                mock.patch.object(eo, "run_variant", side_effect=fake_run), \
                mock.patch.object(eo, "VARIANTS", variants if variants is not None else eo.VARIANTS), \
                redirect_stdout(io.StringIO()) as out:
            failures = eo.identity_hash_selftest()
        return failures, out.getvalue()

    def test_the_probe_checks_identity_hashes_not_the_user_like_identity_probe(self):
        hash_probe = (eo.SELFTEST_SOURCES / "IdentityHashProbe.java").read_text(encoding="utf-8")
        user_probe = (eo.SELFTEST_SOURCES / "IdentityProbe.java").read_text(encoding="utf-8")
        self.assertIn("System.identityHashCode", hash_probe)
        self.assertIn("getVMOption(\"hashCode\")", hash_probe)
        self.assertNotIn("identityHashCode", user_probe)
        self.assertNotIn("hashCode", user_probe)
        self.assertIn("-XX:hashCode=2", dict((v[0], v[2]) for v in eo.VARIANTS)["identity-hash"])

    def test_a_working_variant_passes_base_variant_and_difference(self):
        failures, out = self.run_check(lambda m, c, cpus, extra: identity_hash_run(extra))
        self.assertEqual(failures, 0, out)
        self.assertEqual(out.count("PASS"), 3, out)
        self.assertIn("every identity hash is 1", out)
        self.assertIn("Object@<hash> vs Object@1", out)

    def test_an_unsupported_option_is_reported_as_a_failure(self):
        failures, out = self.run_check(lambda m, c, cpus, extra: identity_hash_run(extra, supported=False))
        self.assertGreaterEqual(failures, 1)
        self.assertIn("FAIL IdentityHashProbe [identity-hash]: JVM option not supported", out)
        self.assertIn("Unrecognized VM option", out)
        self.assertNotIn("identity text differs", out)

    def test_an_option_accepted_but_ignored_is_a_failure_not_a_silent_pass(self):
        failures, out = self.run_check(lambda m, c, cpus, extra: identity_hash_run(extra, honoured=False))
        self.assertEqual(failures, 2, out)
        self.assertIn("options accepted but identity hashes unchanged", out)
        self.assertIn("FAIL IdentityHashProbe: identity text differs", out)

    def test_a_missing_variant_is_a_failure(self):
        failures, out = self.run_check(lambda *a: self.fail("must not run"),
                                       variants=[v for v in eo.VARIANTS if v[0] != "identity-hash"])
        self.assertEqual(failures, 1)
        self.assertIn("no identity-hash variant", out)


class TextOnlyFlagTest(unittest.TestCase):
    """Blocking flags come from the code; a match only in a comment or string is informational."""

    def assertBlocked(self, flag, source):
        flags = flags_of(source)
        self.assertIn(flag, flags, source)
        self.assertIn(flag, eo.BLOCKING_FLAGS)

    def assertTextOnly(self, flag, source):
        flags = flags_of(source)
        self.assertNotIn(flag, flags, source)
        self.assertIn(flag + eo.TEXT_ONLY_SUFFIX, flags, source)
        self.assertNotIn(flag + eo.TEXT_ONLY_SUFFIX, eo.BLOCKING_FLAGS)
        self.assertIn("comment or string", eo.RISK_NOTES[flag + eo.TEXT_ONLY_SUFFIX])

    def test_system_in_only_in_a_comment_with_an_in_memory_scanner(self):
        self.assertTextOnly("stdin", '// works the same with new Scanner(System.in)\n'
                                     'Scanner sc = new Scanner("25\\nAda\\n");')
        self.assertTextOnly("stdin", '/* System.console() */ Scanner sc = new Scanner(text);')

    def test_real_system_in_is_blocked(self):
        self.assertBlocked("stdin", "Scanner sc = new Scanner(System.in);")
        self.assertBlocked("stdin", '// reads a line\nString s = System.console().readLine();')

    def test_random_in_a_comment_does_not_hide_real_stdin(self):
        flags = flags_of("// the secret could come from new Random()\nint secret = 42;\n"
                         "Scanner sc = new Scanner(System.in);")
        self.assertIn("stdin", flags)
        self.assertIn("random" + eo.TEXT_ONLY_SUFFIX, flags)
        self.assertNotIn("random", flags)

    def test_hashmap_only_in_a_string_or_comment_does_not_block(self):
        self.assertTextOnly("hash-order", 'System.out.println("unlike a HashMap, a TreeMap is sorted");')
        self.assertTextOnly("hash-order", 'Map<String, Integer> m = new TreeMap<>(); // not a HashMap')

    def test_real_hashmap_is_blocked(self):
        self.assertBlocked("hash-order", "Map<String, Integer> m = new HashMap<>();")
        self.assertBlocked("hash-order", 'var s = Set.of("a", "b");')

    def test_literals_that_look_like_comments_or_quotes_do_not_hide_real_calls(self):
        # Each literal is followed by a real call on the same line: blanking must stop at the
        # literal's end, not swallow the code after it.
        for prefix in ['String s = "// not a comment"; ', 'String s = "/* not a comment"; ',
                       "char q = '\"'; ", "char q = '\\''; ", 'String e = "a\\"b"; ', 'String e = "\\\\"; ',
                       '/* block */ ', 'String t = """\n  "quoted" // and /* this\n  """; ']:
            self.assertBlocked("stdin", prefix + "Scanner sc = new Scanner(System.in);")
            self.assertBlocked("hash-order", prefix + "Map<String, Integer> m = new HashMap<>();")

    def test_informational_flags_still_see_the_raw_source(self):
        self.assertIn("fail-fast", flags_of("// may throw ConcurrentModificationException\nlist.remove(0);"))
        self.assertIn("locale-format", flags_of('String s = "x"; // or String.format'))

    def test_the_lessons_affected_examples(self):
        def pre(spec):
            return eo.precheck(*spec.split("/"))

        for spec in ["scanner/ScannerBasicsExample", "scanner/ScannerNextIntNextLinePitfallExample"]:
            result = pre(spec)
            self.assertIsNone(result["status"], spec)
            self.assertNotIn("stdin", result["flags"], spec)
            self.assertIn("stdin" + eo.TEXT_ONLY_SUFFIX, result["flags"], spec)
        # ScannerBasicsExample is blocked, but by its nextDouble() (scanner-locale), not by stdin.
        self.assertEqual(eo.blocking_flags(pre("scanner/ScannerBasicsExample")["flags"]), ["scanner-locale"])
        self.assertFalse(eo.BLOCKING_FLAGS.intersection(pre("scanner/ScannerNextIntNextLinePitfallExample")["flags"]))
        self.assertRegex(eo.describe("scanner/ScannerNextIntNextLinePitfallExample"), r"^WILL_RUN\s.*stdin:text-only")
        for spec in ["maps/TreeMapExample", "sets/TreeSetExample"]:
            result = pre(spec)
            self.assertFalse(eo.BLOCKING_FLAGS.intersection(result["flags"]), spec)
            self.assertIn("hash-order" + eo.TEXT_ONLY_SUFFIX, result["flags"], spec)
        guessing = pre("while-do-while/NumberGuessingGameExample")
        self.assertIn("stdin", guessing["flags"])
        self.assertIn("random" + eo.TEXT_ONLY_SUFFIX, guessing["flags"])
        self.assertRegex(eo.describe("while-do-while/NumberGuessingGameExample"), r"^WILL_BE_BLOCKED \(stdin\)")
        self.assertEqual(pre("dynamic-queries-with-specifications/SingleSpecificationExample")["status"], "NON_JDK")


class ScannerLocaleFlagTest(unittest.TestCase):
    """Scanner reads numbers with Locale.getDefault(FORMAT); "5.6" fails where "," is the decimal separator."""

    def assertBlocked(self, source):
        self.assertIn("scanner-locale", flags_of(source), source)

    def assertNotBlocked(self, source):
        self.assertNotIn("scanner-locale", flags_of(source), source)

    def test_decimal_reads_on_a_default_locale_scanner(self):
        for call in ["nextDouble()", "nextFloat()", "nextBigDecimal()", "hasNextDouble()", "hasNextFloat()",
                     "hasNextBigDecimal()"]:
            self.assertBlocked(f'Scanner sc = new Scanner("5.6");\nvar x = sc.{call};')
        self.assertBlocked('var in = new Scanner("1.5 2.5");\ndouble d = in.nextDouble();')
        self.assertBlocked('java.util.Scanner in = new java.util.Scanner("1.5");\ndouble d = in.nextDouble();')
        self.assertBlocked('try (Scanner sc = new Scanner(text)) { double d = sc.nextDouble(); }')
        self.assertBlocked("static double read(Scanner in) { return in.nextDouble(); }")
        self.assertBlocked('double d = new Scanner("1.5").nextDouble();')
        self.assertBlocked('double d = new Scanner(String.valueOf(x)).nextDouble();')

    def test_a_fixed_locale_exempts_that_scanner_and_leaves_a_note(self):
        for source in ['Scanner sc = new Scanner("5.6");\nsc.useLocale(Locale.ROOT);\ndouble d = sc.nextDouble();',
                       'Scanner sc = new Scanner("5.6").useLocale(Locale.US);\ndouble d = sc.nextDouble();',
                       'var sc = new Scanner("5,6").useLocale(Locale.of("tr", "TR"));\ndouble d = sc.nextDouble();']:
            flags = flags_of(source)
            self.assertNotIn("scanner-locale", flags, source)
            self.assertIn("scanner-locale-set", flags, source)
            self.assertNotIn("scanner-locale-set", eo.BLOCKING_FLAGS)
            self.assertIn("useLocale", eo.RISK_NOTES["scanner-locale-set"])

    def test_the_default_locale_or_another_scanners_locale_does_not_exempt(self):
        self.assertBlocked('Scanner sc = new Scanner("5.6");\nsc.useLocale(Locale.getDefault());\n'
                           "double d = sc.nextDouble();")
        self.assertBlocked('Scanner a = new Scanner("1").useLocale(Locale.ROOT);\nScanner b = new Scanner("5.6");\n'
                           "int i = a.nextInt();\ndouble d = b.nextDouble();")

    def test_integer_and_text_reads_and_other_next_double_receivers_are_not_flagged(self):
        self.assertNotBlocked('Scanner sc = new Scanner("42 7");\nint a = sc.nextInt();\nlong b = sc.nextLong();\n'
                              "boolean ok = sc.hasNextInt();\nString w = sc.next();\nString l = sc.nextLine();")
        self.assertNotBlocked("Random r = new Random(1);\ndouble d = r.nextDouble();")
        self.assertNotBlocked("PrimitiveIterator.OfDouble it = DoubleStream.of(1.5).iterator();\n"
                              "double d = it.nextDouble();")

    def test_a_decimal_read_only_in_a_comment_or_string_does_not_block(self):
        source = ('Scanner sc = new Scanner("42");\n// sc.nextDouble() would read "5.6" with the default locale\n'
                  'System.out.println("call sc.nextDouble() for decimals");\nint n = sc.nextInt();')
        flags = flags_of(source)
        self.assertNotIn("scanner-locale", flags)
        self.assertIn("scanner-locale" + eo.TEXT_ONLY_SUFFIX, flags)

    def test_the_lessons_affected_examples(self):
        self.assertRegex(eo.describe("scanner/ScannerBasicsExample"), r"^WILL_BE_BLOCKED \(scanner-locale\)")
        for name in ["ScannerNextIntNextLinePitfallExample", "ScannerDelimiterExample", "ScannerExceptionHandlingExample"]:
            self.assertRegex(eo.describe(f"scanner/{name}"), r"^WILL_RUN\s", name)

    def test_no_published_example_reads_decimals_with_the_default_locale(self):
        manifest = Path(__file__).resolve().parent / "manifest.tsv"
        for line in manifest.read_text(encoding="utf-8").splitlines()[1:]:
            if line.strip():
                spec = "/".join(line.split("\t")[:2])
                self.assertNotIn("scanner-locale", eo.precheck(*spec.split("/"))["flags"], spec)


class IdentityTextFlagTest(unittest.TestCase):
    """An array converted to text prints type + identity hash ("[I@1b6d3586"), never its contents."""

    def assertIdentity(self, source):
        self.assertIn("identity-text", flags_of(source), source)

    def assertNoIdentity(self, source):
        flags = flags_of(source)
        self.assertNotIn("identity-text", flags, source)
        self.assertNotIn("identity-text" + eo.TEXT_ONLY_SUFFIX, flags, source)

    def test_an_array_in_string_concatenation(self):
        self.assertIdentity('int[] numbers = {1, 2};\nSystem.out.println("numbers: " + numbers);')
        self.assertIdentity('String[] names = {"a"};\nString s = names + " are names";')
        self.assertIdentity('int[][] grid = new int[2][2];\nString s = "";\ns += grid;')
        self.assertIdentity('int values[] = {1};\nSystem.out.println("v=" + values);')
        self.assertIdentity('static void show(String... items) { System.out.println("items " + items); }')

    def test_an_array_printed_directly_or_converted_explicitly(self):
        self.assertIdentity("int[] numbers = {1, 2};\nSystem.out.println(numbers);")
        self.assertIdentity("Integer[] boxed = {1};\nSystem.out.print(boxed);")
        self.assertIdentity("double[] d = {1.0};\nnew StringBuilder().append(d);")
        self.assertIdentity("int[] a = {1};\nString s = String.valueOf(a);")
        self.assertIdentity("int[] a = {1};\nString s = a.toString();")
        self.assertIdentity("int[] a = {1};\nString s = Objects.toString(a);")
        self.assertIdentity("char[][] rows = {{'a'}};\nSystem.out.println(rows);")
        self.assertIdentity("char[] letters = {'a'};\nSystem.out.println(\"letters: \" + letters);")

    def test_direct_hash_code_or_object_to_string(self):
        self.assertIdentity("System.out.println(new Object().hashCode());")
        self.assertIdentity("String s = Object.toString(x);")

    def test_the_pattern_only_in_a_comment_or_string_does_not_block(self):
        source = ('int[] numbers = {1, 2};\n// System.out.println("numbers: " + numbers);\n'
                  'System.out.println("print numbers or numbers.toString() directly");')
        flags = flags_of(source)
        self.assertNotIn("identity-text", flags)
        self.assertIn("identity-text" + eo.TEXT_ONLY_SUFFIX, flags)
        only_in_string = flags_of('System.out.println("int[] numbers + numbers");')
        self.assertNotIn("identity-text", only_in_string)
        self.assertEqual(only_in_string, ["identity-text" + eo.TEXT_ONLY_SUFFIX])

    def test_array_contents_lengths_and_elements_are_not_identity_text(self):
        self.assertNoIdentity('int[] numbers = {1, 2};\nSystem.out.println("all: " + Arrays.toString(numbers));')
        self.assertNoIdentity('int[] numbers = {1, 2};\nSystem.out.println("len " + numbers.length + numbers[0]);')
        self.assertNoIdentity('int[][] g = new int[2][2];\nSystem.out.println(Arrays.deepToString(g) + g[0][1]);')
        self.assertNoIdentity("char[] letters = {'a', 'b'};\nSystem.out.println(letters);\n"
                              "String s = String.valueOf(letters);")
        self.assertNoIdentity("int[] a = {1};\nint count = 0;\nSystem.out.println(\"count \" + count);\n"
                              "System.out.println(count + a.length);\na[0]++;")
        self.assertNoIdentity("static int[] build() { return new int[0]; }\n"
                              "int total = 1;\nSystem.out.println(\"total \" + total);")
        self.assertNoIdentity('List<String> names = List.of("a");\nSystem.out.println("names " + names);')

    def test_declared_dimensions(self):
        code = eo.strip_comments_and_strings(
            "int[][] grid = new int[2][2];\nint cells[][] = new int[1][1];\nint[] values = {1};\n"
            "static void rows(int[]... rows) {}\nstatic void items(String... items) {}\n"
            "char[] letters = {'a'};\nchar[]... lines;\nstatic int[] build() { return new int[0]; }")
        self.assertEqual(eo.array_variables(code), {
            "grid": (False, 2), "cells": (False, 2), "values": (False, 1), "rows": (False, 2),
            "items": (False, 1), "letters": (True, 1), "lines": (False, 2)})

    def test_varargs_of_arrays_is_an_array_of_arrays(self):
        self.assertIdentity("static void show(int[]... rows) { System.out.println(\"rows \" + rows); }")
        self.assertIdentity("static void show(int[]... rows) { System.out.println(rows); }")
        self.assertNoIdentity("static void show(int[]... rows) {\n"
                              "    System.out.println(Arrays.deepToString(rows) + Arrays.toString(rows[0]));\n}")

    def test_arrays_to_string_on_an_array_of_arrays(self):
        self.assertIdentity('int[][] grid = {{1, 2}, {3, 4}};\n'
                            'System.out.println("rows: " + Arrays.toString(grid));')
        self.assertIdentity("int grid[][] = new int[2][2];\nString s = Arrays.toString(grid);")
        self.assertIdentity('String[][] names = {{"a"}};\nSystem.out.println(Arrays.toString(names));')
        self.assertIdentity("int[][][] cube = new int[2][2][2];\nString s = Arrays.toString(cube);")
        self.assertIdentity("int[][] grid = new int[2][2];\nString s = java.util.Arrays.toString(grid);")
        self.assertIdentity("static void show(int[]... rows) { System.out.println(Arrays.toString(rows)); }")

    def test_arrays_to_string_on_an_inline_nested_array(self):
        self.assertIdentity("String s = Arrays.toString(new int[][]{{1}, {2}});")
        self.assertIdentity("String s = Arrays.toString(new int[2][3]);")
        self.assertNoIdentity("String s = Arrays.toString(new int[]{1, 2});")

    def test_deep_to_string_rows_and_one_dimensional_arrays_are_not_identity_text(self):
        self.assertNoIdentity('int[][] grid = {{1, 2}, {3, 4}};\n'
                              'System.out.println("deep: " + Arrays.deepToString(grid));\n'
                              'System.out.println("row: " + Arrays.toString(grid[1]));\n'
                              "System.out.println(grid[1][0] + grid.length);")
        self.assertNoIdentity('int[] numbers = {3, 1};\nSystem.out.println("sorted " + Arrays.toString(numbers));')
        self.assertNoIdentity('System.out.println("origins: " + Arrays.toString(annotation.origins()));')

    def test_nested_arrays_to_string_only_in_a_comment_or_string_does_not_block(self):
        source = ('int[][] grid = {{1}};\n// Arrays.toString(grid) would print [[I@...]\n'
                  'System.out.println("not Arrays.toString(grid) but " + Arrays.deepToString(grid));')
        flags = flags_of(source)
        self.assertNotIn("identity-text", flags)
        self.assertIn("identity-text" + eo.TEXT_ONLY_SUFFIX, flags)

    def test_the_lessons_affected_examples(self):
        for name in ["ArrayBasicsExample", "MultiDimensionalArrayExample"]:
            self.assertIn("identity-text", eo.precheck("arrays", name)["flags"], name)
            self.assertRegex(eo.describe(f"arrays/{name}"), r"^WILL_BE_BLOCKED \(identity-text\)", name)
        for name in ["ArraysUtilityExample", "ArrayCovarianceExample", "ArraysVsCollectionsExample",
                     "VarargsExample"]:
            self.assertRegex(eo.describe(f"arrays/{name}"), r"^WILL_RUN\s", name)

    def test_no_published_example_is_identity_text(self):
        manifest = Path(__file__).resolve().parent / "manifest.tsv"
        specs = ["/".join(line.split("\t")[:2])
                 for line in manifest.read_text(encoding="utf-8").splitlines()[1:] if line.strip()]
        self.assertTrue(specs)
        for spec in specs:
            self.assertNotIn("identity-text", eo.precheck(*spec.split("/"))["flags"], spec)


# --- text whose format the API does not fix: objects, lambdas, Optional, PriorityQueue, count() ----

NEW_TEXT_FLAGS = ["object-identity", "lambda-identity", "optional-text", "priority-queue-order", "count-elision",
                  "count-unresolved"]
EXAMPLES_DIR = Path(__file__).resolve().parents[2] / "src/main/resources/examples"


def program(body: str, types: str = "") -> str:
    return types + "\nclass Main {\n    public static void main(String[] args) {\n" + body + "\n    }\n}\n"


def published_specs() -> list:
    manifest = Path(__file__).resolve().parent / "manifest.tsv"
    return ["/".join(line.split("\t")[:2])
            for line in manifest.read_text(encoding="utf-8").splitlines()[1:] if line.strip()]


class OutputTextFlagTest(unittest.TestCase):

    def assertFlag(self, flag, source):
        self.assertIn(flag, flags_of(source), source)
        self.assertIn(flag, eo.BLOCKING_FLAGS)

    def assertNoFlag(self, flag, source):
        flags = flags_of(source)
        self.assertNotIn(flag, flags, source)
        self.assertNotIn(flag + eo.TEXT_ONLY_SUFFIX, flags, source)

    # object-identity --------------------------------------------------------------------
    DOG = "class Dog { String name = \"Rex\"; }\n"
    CAT = "class Cat { public String toString() { return \"Cat\"; } }\n"

    def test_an_object_without_to_string_printed_as_text(self):
        for body in ['Dog d = new Dog();\nSystem.out.println(d);',
                     'Dog d = new Dog();\nSystem.out.println("dog: " + d);',
                     'Dog d = new Dog();\nString s = d + "!";',
                     'Dog d = new Dog();\nString s = "";\ns += d;',
                     'Dog d = new Dog();\nSystem.out.printf("%s%n", d);',
                     'Dog d = new Dog();\nString s = String.valueOf(d);',
                     'Dog d = new Dog();\nString s = d.toString();',
                     'Dog d = new Dog();\nString s = Objects.toString(d, "-");',
                     'Dog d = new Dog();\nnew StringBuilder().append(d);',
                     'var d = new Dog();\nSystem.out.println(d);',
                     'System.out.println(new Dog());',
                     'System.out.println("new: " + new Dog());',
                     'List<Dog> dogs = List.of(new Dog());\nSystem.out.println(dogs);',
                     'Map<String, Dog> byName = new TreeMap<>();\nSystem.out.println("map " + byName);',
                     'Dog[] dogs = {new Dog()};\nSystem.out.println(Arrays.toString(dogs));',
                     'List<Dog> dogs = new ArrayList<>();\ndogs.forEach(System.out::println);',
                     'for (Dog d : List.of(new Dog())) { System.out.println(d); }']:
            self.assertFlag("object-identity", program(body, self.DOG))

    def test_this_printed_inside_a_class_without_to_string(self):
        self.assertFlag("object-identity", program("new Dog().show();",
                                                   'class Dog { void show() { System.out.println("I am " + this); } }'))

    def test_an_overridden_or_inherited_to_string_is_not_identity(self):
        self.assertNoFlag("object-identity", program('Cat c = new Cat();\nSystem.out.println(c + " " + new Cat());', self.CAT))
        self.assertNoFlag("object-identity", program('Kitten k = new Kitten();\nSystem.out.println(k);',
                                                     self.CAT + "class Kitten extends Cat { }\n"))
        self.assertNoFlag("object-identity", program('Base b = new Base();\nSystem.out.println(b);',
                                                     'abstract class Shape { public abstract String toString(); }\n'
                                                     'class Base extends Shape { public String toString() { return "B"; } }'))

    def test_a_class_without_to_string_used_only_through_its_methods_is_not_identity(self):
        for body in ['Dog d = new Dog();\nSystem.out.println(d.name);',
                     'Dog d = new Dog();\nSystem.out.println("name: " + d.name + d.hashName());',
                     'Dog d = new Dog();\nshow(d);',
                     'Dog d = new Dog();\nSystem.out.println(describe(d));',
                     'Dog d = new Dog();\nSystem.out.println(d.getClass().getSimpleName());',
                     'Dog d = new Dog();\nSystem.out.println(d == null);']:
            self.assertNoFlag("object-identity", program(body, self.DOG))

    def test_enums_records_and_jdk_types_are_not_object_identity(self):
        self.assertNoFlag("object-identity", program("Color c = Color.RED;\nSystem.out.println(c);", "enum Color { RED }"))
        self.assertNoFlag("object-identity", program("Point p = new Point(1, 2);\nSystem.out.println(p);",
                                                     "record Point(int x, int y) {}"))
        self.assertNoFlag("object-identity", program(
            'List<String> xs = List.of("a");\nStringBuilder sb = new StringBuilder();\n'
            'System.out.println(xs + " " + sb + new ArrayList<>());'))
        self.assertNoFlag("object-identity", program("Oops e = new Oops();\nSystem.out.println(e);",
                                                     "class Oops extends RuntimeException { }"))

    def test_a_variable_is_identity_only_if_every_class_it_can_hold_is(self):
        hierarchy = "interface Animal { }\nclass Dog implements Animal { }\n" + self.CAT.replace("class Cat", "class Cat implements Animal")
        self.assertNoFlag("object-identity", program("Animal a = pick();\nSystem.out.println(a);", hierarchy))
        self.assertFlag("object-identity", program("Animal a = new Dog();\nSystem.out.println(a);", hierarchy))
        self.assertNoFlag("object-identity", program("Animal a = new Cat();\nSystem.out.println(a);", hierarchy))
        only_dogs = "interface Animal { }\nclass Dog implements Animal { }\nclass Puppy extends Dog { }\n"
        self.assertFlag("object-identity", program("Animal a = pick();\nSystem.out.println(a);", only_dogs))

    def test_a_name_reused_with_a_to_string_type_is_not_flagged(self):
        self.assertNoFlag("object-identity", program("Dog x = new Dog();\nshow(x);\n}\nstatic void other() {\n"
                                                     "Cat x = new Cat();\nSystem.out.println(x);", self.DOG + self.CAT))

    def test_the_object_check_only_in_a_comment_or_string(self):
        self.assertNoFlag("object-identity", program('Dog d = new Dog();\n// System.out.println(d);\n'
                                                     'System.out.println("print d directly: " + d.name);', self.DOG))

    # lambda-identity --------------------------------------------------------------------
    def test_lambdas_method_references_and_anonymous_classes_printed_as_text(self):
        for body in ['Runnable r = () -> {};\nSystem.out.println(r);',
                     'Function<String, Integer> f = String::length;\nSystem.out.println("f=" + f);',
                     'Predicate<String> p = s -> s.isEmpty();\nSystem.out.println(p);',
                     'Comparator<String> c = Comparator.comparing(String::length);\nSystem.out.println(c);',
                     'Supplier<String> s = new Supplier<>() { public String get() { return "x"; } };\n'
                     'System.out.println(s);',
                     'Greeter g = name -> "hi " + name;\nSystem.out.println(g);']:
            self.assertFlag("lambda-identity", program(body, "interface Greeter { String greet(String n); }"))

    def test_calling_a_lambda_or_an_anonymous_class_with_to_string_is_not_lambda_identity(self):
        for body in ['Function<String, Integer> f = String::length;\nSystem.out.println(f.apply("abc"));',
                     'Predicate<String> p = s -> s.isEmpty();\nSystem.out.println("empty? " + p.test(""));',
                     'Supplier<String> s = () -> "x";\nSystem.out.println(s.get());',
                     'Runnable r = new Runnable() { public void run() {} public String toString() { return "R"; } };\n'
                     'System.out.println(r);',
                     'List<String> names = List.of("a");\nnames.forEach(System.out::println);']:
            self.assertNoFlag("lambda-identity", program(body))

    # optional-text ----------------------------------------------------------------------
    def test_optional_printed_as_text(self):
        for body in ['Optional<String> o = Optional.of("a");\nSystem.out.println(o);',
                     'Optional<String> o = Optional.empty();\nSystem.out.println("o=" + o);',
                     'OptionalInt m = IntStream.of(1).max();\nSystem.out.println(m);',
                     'var o = names.stream().findFirst();\nSystem.out.println(o);',
                     'System.out.println(Optional.of("x"));',
                     'System.out.println("first: " + names.stream().filter(s -> s.isEmpty()).findFirst());',
                     'System.out.println(names.stream().max(Comparator.naturalOrder()));',
                     'System.out.println(IntStream.of(1, 2).average());',
                     'System.out.println(names.stream().reduce((a, b) -> a + b));',
                     'System.out.printf("%s%n", Optional.empty());']:
            self.assertFlag("optional-text", program(body))

    def test_optional_values_are_not_optional_text(self):
        for body in ['Optional<String> o = Optional.of("a");\nSystem.out.println(o.get() + o.isPresent());',
                     'Optional<String> o = Optional.empty();\nSystem.out.println(o.orElse("none"));',
                     'System.out.println(names.stream().findFirst().orElse("none"));',
                     'System.out.println(names.stream().reduce("", (a, b) -> a + b));',
                     'System.out.println(Math.max(1, 2) + Collections.max(names) + Integer.max(3, 4));',
                     'System.out.println(IntStream.of(1, 2).average().getAsDouble());',
                     'Optional<String> o = Optional.of("a");\no.ifPresent(v -> System.out.println("found: " + v));',
                     'System.out.println(student.average());']:
            self.assertNoFlag("optional-text", program(body))

    # priority-queue-order ---------------------------------------------------------------
    def test_priority_queue_printed_iterated_or_copied(self):
        for body in ['PriorityQueue<Integer> pq = new PriorityQueue<>(List.of(3, 1));\nSystem.out.println(pq);',
                     'Queue<Integer> pq = new PriorityQueue<>();\nSystem.out.println("pq " + pq);',
                     'var pq = new PriorityQueue<Integer>();\nfor (int x : pq) { System.out.println(x); }',
                     'Queue<Integer> pq = new PriorityQueue<>();\npq.forEach(System.out::println);',
                     'Queue<Integer> pq = new PriorityQueue<>();\nSystem.out.println(pq.stream().toList());',
                     'Queue<Integer> pq = new PriorityQueue<>();\nList<Integer> l = new ArrayList<>(pq);',
                     'System.out.println(new PriorityQueue<>(List.of(3, 1)));']:
            self.assertFlag("priority-queue-order", program(body))

    def test_priority_queue_poll_and_peek_are_fixed(self):
        self.assertNoFlag("priority-queue-order", program(
            'Queue<Integer> pq = new PriorityQueue<>(List.of(3, 1));\n'
            'System.out.println("head " + pq.peek() + " size " + pq.size());\n'
            'while (!pq.isEmpty()) { System.out.println(pq.poll()); }\n'
            'Queue<Integer> copy = new PriorityQueue<>(pq);\nSystem.out.println(copy.poll());'))
        self.assertNoFlag("priority-queue-order", program(
            'Queue<Integer> q = new ArrayDeque<>(List.of(3, 1));\nSystem.out.println(q);'))

    # count-elision / stream-side-effects ------------------------------------------------
    def test_side_effects_in_a_pipeline_that_ends_in_count(self):
        for body in ['long n = Stream.of(1, 2).peek(x -> System.out.println(x)).count();',
                     'long n = names.stream().map(s -> { System.out.println(s); return s; }).count();',
                     'Stream<String> s = names.stream().peek(System.out::println);\nlong n = s.count();']:
            self.assertFlag("count-elision", program(body))

    def test_count_without_side_effects_and_queue_peek_are_not_count_elision(self):
        for body in ['long n = names.stream().filter(s -> s.isEmpty()).count();\nSystem.out.println(n);',
                     'Queue<Integer> q = new ArrayDeque<>();\nSystem.out.println(q.peek() + " " + q.stream().count());',
                     'List<String> names = List.of("a");\n'
                     'names.stream().peek(System.out::println).toList();\nlong n = names.stream().count();']:
            self.assertNoFlag("count-elision", program(body))
            self.assertNoFlag("count-unresolved", program(body))

    def test_count_follows_var_streams_reassignments_and_declared_methods(self):
        for body in ['var noisy = names.stream().peek(System.out::println);\nlong n = noisy.count();',
                     'var a = names.stream().peek(x -> System.out.println(x));\nvar b = a.map(String::trim);\n'
                     'System.out.println(b.count());',
                     'var s = names.stream().map(x -> { System.out.println(x); return x; });\nlong n = s.count();',
                     'Stream<String> s = names.stream();\ns = s.peek(System.out::println);\nlong n = s.count();',
                     'long n = noisy().count();\n}\n'
                     'static Stream<String> noisy() { return List.of("a").stream().peek(System.out::println);',
                     'long n = names.stream().map(Main::log).count();\n}\n'
                     'static String log(String s) { System.out.println(s); return s;',
                     'long n = names.stream().filter(x -> check(x)).count();\n}\n'
                     'static boolean check(String s) { show(s); return true; }\n'
                     'static void show(String s) { System.out.println(s);']:
            self.assertFlag("count-elision", program(body))

    def test_count_on_clean_var_streams_is_not_flagged(self):
        for body in ['List<String> names = List.of("a");\nvar s = names.stream().filter(x -> x.isEmpty());\n'
                     'System.out.println(s.count());',
                     'List<String> names = List.of("a");\nvar o = Optional.of("a").map(String::trim);\n'
                     'System.out.println(names.stream().count() + o.get());',
                     'List<String> names = List.of("a");\nSystem.out.println(total(names.stream()));\n}\n'
                     'static long total(Stream<String> s) { return s.count();',
                     'long n = clean().count();\n}\nstatic Stream<String> clean() { return Stream.of("a");']:
            self.assertNoFlag("count-elision", program(body))
            self.assertNoFlag("count-unresolved", program(body))

    def test_count_on_a_stream_that_cannot_be_followed_is_blocked_not_passed(self):
        self.assertIn("count-unresolved", eo.BLOCKING_FLAGS)
        for body in ['List<String> names = List.of("a");\nnames.stream().peek(System.out::println).toList();\n'
                     'System.out.println(total(names.stream()));\n}\n'
                     'static long total(Stream<String> s) { return s.count();',
                     'List<String> names = List.of("a");\nnames.stream().peek(System.out::println).toList();\n'
                     'System.out.println(Helper.make().count() + other().count());',
                     'List<String> names = List.of("a");\nnames.stream().map(x -> { System.out.println(x); return x; })'
                     '.toList();\nSystem.out.println(this.items.count());']:
            self.assertFlag("count-unresolved", program(body))
            self.assertNoFlag("count-elision", program(body))

    def test_stream_side_effects_are_informational(self):
        self.assertNotIn("stream-side-effects", eo.BLOCKING_FLAGS)
        self.assertIn("stream-side-effects", flags_of(program(
            'names.stream().peek(s -> System.out.println(s)).anyMatch(s -> s.isEmpty());')))
        self.assertIn("stream-side-effects", flags_of(program(
            'names.stream().filter(s -> { System.out.println(s); return true; }).toList();')))
        self.assertNotIn("stream-side-effects", flags_of(program(
            'Queue<Integer> q = new ArrayDeque<>();\nSystem.out.println(q.peek());\n'
            'names.stream().map(String::length).forEach(System.out::println);')))

    # companions -------------------------------------------------------------------------
    def test_types_from_a_companion_are_known(self):
        main = program("Dog d = new Dog();\nSystem.out.println(d);")
        self.assertNotIn("object-identity", flags_of(main))  # Dog unknown: never guessed
        self.assertIn("object-identity", eo.contract_flags(main, main + self.DOG))
        self.assertNotIn("object-identity", eo.contract_flags(main, main + self.DOG.replace(
            "}", "public String toString() { return name; } }")))

    # the lessons ------------------------------------------------------------------------
    def test_the_lessons_affected_examples(self):
        expected = {"queues-collections-utility/PriorityQueueExample": "priority-queue-order",
                    "terminal-operations/ShortCircuitExample": "count-elision",
                    "stream-fundamentals/LazyEvaluationExample": "count-elision"}
        for spec, flag in expected.items():
            self.assertIn(flag, eo.precheck(*spec.split("/"))["flags"], spec)
            self.assertRegex(eo.describe(spec), r"^WILL_BE_BLOCKED \(.*" + flag, spec)
        for spec in ["optional/OptionalCreationExample", "optional/OrElseExample", "optional/IfPresentExample",
                     "terminal-operations/CountMinMaxExample", "terminal-operations/ReduceExample",
                     "terminal-operations/FindMatchExample", "queues-collections-utility/QueueBasicsExample",
                     "queues-collections-utility/ArrayDequeAsStackExample",
                     "introduction-to-generics/GenericInterfaceExample", "polymorphism/InstanceofDesignExample"]:
            self.assertRegex(eo.describe(spec), r"^WILL_RUN\s", spec)

    def test_no_published_example_is_blocked_by_the_new_flags(self):
        specs = published_specs()
        self.assertEqual(len(specs), len(set(specs)))
        self.assertGreaterEqual(len(specs), 83)
        for spec in specs:
            flags = eo.precheck(*spec.split("/"))["flags"]
            for flag in NEW_TEXT_FLAGS:
                self.assertNotIn(flag, flags, spec)
                self.assertNotIn(flag + eo.TEXT_ONLY_SUFFIX, flags, spec)


class HashOrderCoverageTest(unittest.TestCase):

    def test_other_hash_maps_immutable_copies_and_their_collectors_are_hash_order(self):
        for body in ['Map<String, Integer> m = new ConcurrentHashMap<>();',
                     'Set<String> s = ConcurrentHashMap.newKeySet();',
                     'Map<String, Integer> m = new IdentityHashMap<>();',
                     'Map<String, Integer> m = new WeakHashMap<>();',
                     'Map<String, Integer> m = new Hashtable<>();',
                     'Properties p = new Properties();\np.setProperty("a", "1");\nSystem.out.println(p);',
                     'var p = new java.util.Properties();',
                     'Set<String> s = Set.copyOf(List.of("b", "a"));',
                     'Map<String, Integer> m = Map.copyOf(new TreeMap<>());',
                     'Map<String, Integer> m = Map.ofEntries(Map.entry("a", 1));',
                     'Set<String> s = names.stream().collect(Collectors.toUnmodifiableSet());',
                     'var m = names.stream().collect(Collectors.toUnmodifiableMap(x -> x, String::length));',
                     'var m = names.stream().collect(Collectors.toConcurrentMap(x -> x, String::length));',
                     'var m = names.stream().collect(Collectors.groupingByConcurrent(String::length));',
                     'names.stream().unordered().forEachOrdered(System.out::println);',
                     'Set<String> s = names.stream().collect(Collectors.toCollection(HashSet::new));']:
            flags = flags_of(program(body))
            self.assertIn("hash-order", flags, body)
            self.assertIn("hash-order", eo.blocking_flags(flags), body)

    def test_ordered_collections_and_list_copies_are_not_hash_order(self):
        for body in ['Map<String, Integer> m = new LinkedHashMap<>();\nSet<String> s = new LinkedHashSet<>();',
                     'Map<String, Integer> m = new TreeMap<>();\nSet<String> s = new TreeSet<>();',
                     'Map<Day, Integer> m = new EnumMap<>(Day.class);\nSet<Day> s = EnumSet.allOf(Day.class);',
                     'Map<String, Integer> m = new ConcurrentSkipListMap<>();',
                     'var e = Map.entry("a", 1);\nList<String> l = List.copyOf(names);',
                     'List<String> l = names.stream().collect(Collectors.toUnmodifiableList());',
                     'IdentityHashMapDemo d = new IdentityHashMapDemo();']:
            flags = flags_of(program(body))
            self.assertNotIn("hash-order", flags, body)
        self.assertIn("default-env", eo.blocking_flags(flags_of(program('System.getProperties().list(System.out);'))))
        self.assertIn("hash-order" + eo.TEXT_ONLY_SUFFIX,
                      flags_of(program('// a ConcurrentHashMap would not keep this order\nList<String> l = List.of("a");')))


class ForEachOrderFlagTest(unittest.TestCase):
    FLAG = "stream-foreach-order"

    def test_stream_for_each_on_a_sequential_stream_is_a_risk_note(self):
        self.assertNotIn(self.FLAG, eo.BLOCKING_FLAGS)
        self.assertIn("forEachOrdered", eo.RISK_NOTES[self.FLAG])
        for body in ['IntStream.range(1, 5).forEach(System.out::println);',
                     'List<String> names = List.of("a");\nnames.stream().map(String::trim).forEach(System.out::println);',
                     'Stream.of("a", "b").forEach(s -> System.out.println(s));',
                     'Arrays.stream(new int[] {1, 2}).forEach(System.out::println);',
                     'var s = Stream.of("a");\ns.forEach(System.out::println);',
                     'Stream<String> s = Stream.of("a");\ns.filter(x -> true).forEach(System.out::println);',
                     'try (var lines = Files.lines(Path.of("a.txt"))) { lines.forEach(System.out::println); }',
                     'words().forEach(System.out::println);\n}\nstatic Stream<String> words() { return Stream.of("a");']:
            flags = flags_of(program(body))
            self.assertIn(self.FLAG, flags, body)

    def test_iterable_and_map_for_each_and_for_each_ordered_are_not_flagged(self):
        for body in ['List<String> names = List.of("a");\nnames.forEach(System.out::println);',
                     'Map<String, Integer> m = new TreeMap<>();\nm.forEach((k, v) -> System.out.println(k + v));',
                     'Deque<Integer> d = new ArrayDeque<>();\nd.forEach(System.out::println);',
                     'List<String> names = List.of("a");\nnames.stream().forEachOrdered(System.out::println);',
                     'IntStream.range(1, 5).forEachOrdered(System.out::println);',
                     'Optional<String> o = Optional.of("a");\no.map(String::trim).ifPresent(System.out::println);',
                     'List<String> names = List.of("a");\nnames.stream().toList().forEach(System.out::println);']:
            self.assertNotIn(self.FLAG, flags_of(program(body)), body)

    def test_parallel_and_unordered_sources_stay_blocked_by_their_own_flags(self):
        flags = flags_of(program('List<Integer> xs = List.of(1);\nxs.parallelStream().forEach(System.out::println);'))
        self.assertIn("parallel", eo.blocking_flags(flags))
        self.assertNotIn(self.FLAG, flags)
        flags = flags_of(program('var s = Stream.of(1).parallel();\ns.forEach(System.out::println);'))
        self.assertIn("parallel", eo.blocking_flags(flags))
        self.assertNotIn(self.FLAG, flags)
        flags = flags_of(program('Set<String> s = new HashSet<>();\ns.forEach(System.out::println);\n'
                                 's.stream().forEachOrdered(System.out::println);'))
        self.assertIn("hash-order", eo.blocking_flags(flags))
        flags = flags_of(program('Queue<Integer> pq = new PriorityQueue<>();\npq.forEach(System.out::println);'))
        self.assertIn("priority-queue-order", eo.blocking_flags(flags))

    def test_the_lessons_for_each_uses(self):
        self.assertIn(self.FLAG, eo.precheck("terminal-operations", "ForEachExample")["flags"])
        noted = [spec for spec in published_specs() if self.FLAG in eo.precheck(*spec.split("/"))["flags"]]
        # IntStreamCreationExample (the only published one) switched to forEachOrdered on 2026-11-05.
        self.assertEqual(noted, [])
        self.assertNotIn(self.FLAG, eo.precheck("primitive-parallel-streams", "IntStreamCreationExample")["flags"])
        for spec in ["file-reading/SearchWordInFileExample", "file-writing/WriteLinesExample"]:
            self.assertNotIn(self.FLAG, eo.precheck(*spec.split("/"))["flags"], spec)


class RecordTextFlagTest(unittest.TestCase):
    POINT = "record Point(int x, int y) { }\n"

    def test_a_record_printed_with_its_implicit_to_string_is_noted_not_blocked(self):
        self.assertNotIn("record-text", eo.BLOCKING_FLAGS)
        self.assertIn("subject to change", eo.RISK_NOTES["record-text"])
        self.assertIn("2026-11-01", eo.RISK_NOTES["record-text"])
        for body in ['Point p = new Point(1, 2);\nSystem.out.println(p);',
                     'var p = new Point(1, 2);\nSystem.out.println("p = " + p);',
                     'System.out.println(new Point(1, 2));',
                     'List<Point> ps = List.of(new Point(1, 2));\nSystem.out.println(ps);',
                     'List<Point> ps = List.of(new Point(1, 2));\nps.forEach(System.out::println);',
                     'Point[] ps = {new Point(1, 2)};\nSystem.out.println(Arrays.toString(ps));',
                     'Shape s = new Point(1, 2);\nSystem.out.printf("%s%n", s);']:
            flags = flags_of(program(body, "interface Shape { }\n" + self.POINT.replace(") {", ") implements Shape {")))
            self.assertIn("record-text", flags, body)
            self.assertEqual(eo.blocking_flags(flags), [], body)
        self.assertIn("record-text", flags_of(program(
            "new Point(1, 2).show();", 'record Point(int x, int y) { void show() { System.out.println("I am " + this); } }')))

    def test_record_components_and_records_with_their_own_to_string_are_not_record_text(self):
        for body in ['Point p = new Point(1, 2);\nSystem.out.println(p.x() + ", " + p.y());',
                     'Point p = new Point(1, 2);\nSystem.out.println(p.equals(new Point(1, 2)));',
                     'Point p = new Point(1, 2);\nSystem.out.println(p.hashCode() == p.hashCode());',
                     'System.out.println(new Point(1, 2).x());']:
            self.assertNotIn("record-text", flags_of(program(body, self.POINT)), body)
        self.assertNotIn("record-text", flags_of(program(
            'Point p = new Point(1, 2);\nSystem.out.println(p);',
            'record Point(int x, int y) { public String toString() { return x + "," + y; } }')))
        self.assertNotIn("record-text", flags_of(program("Color c = Color.RED;\nSystem.out.println(c);", "enum Color { RED }")))

    def test_a_record_from_a_companion_is_known(self):
        main = program("Point p = new Point(1, 2);\nSystem.out.println(p);")
        self.assertNotIn("record-text", flags_of(main))
        self.assertIn("record-text", eo.contract_flags(main, main + self.POINT))

    def test_the_records_rejected_on_2026_11_01_are_noted_and_published_ones_are_not(self):
        for name in ["TeamMutableTrap", "TeamDefensiveCopy", "NestedRecordExample", "SerializableRecordExample"]:
            self.assertIn("record-text", eo.precheck("records", name)["flags"], name)
        for spec in published_specs():
            self.assertNotIn("record-text", eo.precheck(*spec.split("/"))["flags"], spec)


class ExceptionFlagTest(unittest.TestCase):

    def test_messages_and_printed_exceptions_are_informational_with_the_rule_as_note(self):
        source = program('try { run(); } catch (IllegalStateException e) {\n'
                         '    System.out.println("caught: " + e.getMessage());\n    System.out.println(e);\n}')
        flags = flags_of(source)
        self.assertIn("exception-message", flags)
        self.assertIn("exception-text", flags)
        for flag in ("exception-message", "exception-text", "stderr"):
            self.assertNotIn(flag, eo.BLOCKING_FLAGS)
            self.assertIn(flag, eo.RISK_NOTES)
        self.assertIn("string literal", eo.RISK_NOTES["exception-message"])
        self.assertIn("JDK-generated", eo.RISK_NOTES["exception-message"])

    def test_literal_variable_and_jdk_messages_get_the_same_flags_and_the_rule_is_manual(self):
        literal = program('try { throw new IllegalStateException("order not found"); }\n'
                          'catch (IllegalStateException e) { System.out.println(e.getMessage()); }')
        built = program('int id = 42;\ntry { throw new IllegalStateException("order " + id + " not found"); }\n'
                        'catch (IllegalStateException e) { System.out.println(e.getMessage()); }')
        jdk = program('int zero = 0;\ntry { System.out.println(1 / zero); }\n'
                      'catch (ArithmeticException e) { System.out.println(e.getMessage()); }')
        self.assertEqual(flags_of(literal), flags_of(built))
        self.assertEqual(flags_of(literal), flags_of(jdk))
        self.assertEqual(eo.blocking_flags(flags_of(built)), [])
        for text in (eo.RISK_NOTES["exception-message"], eo.__doc__):
            self.assertIn("does not tell a literal", text)
            self.assertIn("manual review rule", text.lower())

    def test_a_caught_exception_used_without_text_is_not_exception_text(self):
        flags = flags_of(program('try { run(); } catch (IOException | RuntimeException e) {\n'
                                 '    System.out.println("failed: " + e.getClass().getSimpleName());\n'
                                 '    throw new IllegalStateException("wrapped", e);\n}'))
        self.assertNotIn("exception-text", flags)
        self.assertNotIn("exception-message", flags)
        self.assertIn("exception-text", flags_of(program(
            'try { run(); } catch (IOException | RuntimeException e) { System.out.println("x " + e); }')))

    def test_stderr_is_noted_and_never_staged(self):
        self.assertIn("stderr", flags_of(program('try { run(); } catch (Exception e) { e.printStackTrace(); }')))
        self.assertIn("stderr", flags_of(program('System.err.println("warn");')))
        self.assertNotIn("stderr", flags_of(program('System.out.println("System.err is not used");')))


# --- pre-checks: main, imports, multi-file -------------------------------------------

class PrecheckTest(Sandbox):

    def test_snippet_without_main_is_not_run(self):
        self.java("demo", "Snippet", "record Point(int x, int y) {}\n")
        self.assertEqual(eo.precheck("demo", "Snippet")["status"], "NO_MAIN")

    def test_non_jdk_import_is_not_run(self):
        self.java("demo", "Spring", "import org.springframework.stereotype.Service;\n" + HELLO.format(name="Spring", text="x"))
        self.assertEqual(eo.precheck("demo", "Spring")["status"], "NON_JDK")
        self.java("demo", "Jdk", "import java.util.List;\nimport javax.crypto.Cipher;\n" + HELLO.format(name="Jdk", text="x"))
        self.assertIsNone(eo.precheck("demo", "Jdk")["status"])

    def uses(self, name, *types):
        """A runnable example using each given type from another file."""
        lines = "".join(f"    System.out.println({t}.class);\n" for t in types)
        self.java("demo", name, f"class {name} {{\n  public static void main(String[] a) {{\n{lines}  }}\n}}\n")

    def test_type_from_a_sibling_file_makes_that_file_a_companion(self):
        self.java("demo", "Point", "public record Point(int x, int y) {}\n")
        self.uses("PointUsage", "Point")
        result = eo.precheck("demo", "PointUsage")
        self.assertIsNone(result["status"])
        self.assertEqual(result["companions"], ["Point.java"])
        self.assertNotIn("depends_on", result)

    def test_companion_is_found_by_the_type_it_declares_not_by_its_file_name(self):
        self.java("demo", "PlanetEnum", "enum Planet { EARTH }\n")
        self.uses("PlanetUsage", "Planet")
        self.assertEqual(eo.precheck("demo", "PlanetUsage")["companions"], ["PlanetEnum.java"])

    def test_companions_are_followed_transitively_and_cycles_end(self):
        self.java("demo", "First", "class First { Second next; }\n")
        self.java("demo", "Second", "class Second { Third next; First back; }\n")
        self.java("demo", "Third", "class Third { }\n")
        self.uses("Chain", "First")
        self.assertEqual(eo.precheck("demo", "Chain")["companions"], ["First.java", "Second.java", "Third.java"])

    def test_type_declared_in_two_files_is_not_guessed(self):
        self.java("demo", "Left", "class Employee { }\n")
        self.java("demo", "Right", "class Employee { }\n")
        self.uses("Pick", "Employee")
        result = eo.precheck("demo", "Pick")
        self.assertEqual(result["status"], "MULTI_FILE")
        self.assertEqual(result["depends_on"], ["Employee"])
        self.assertNotIn("companions", result)

    def test_non_jdk_import_in_a_companion_is_not_run(self):
        self.java("demo", "Handler", "import org.springframework.stereotype.Service;\nclass Handler { }\n")
        self.uses("Calls", "Handler")
        self.assertEqual(eo.precheck("demo", "Calls")["status"], "NON_JDK")

    def test_a_companion_contract_flag_applies_to_the_example(self):
        self.java("demo", "Clock", "class Clock { long now() { return System.nanoTime(); } }\n")
        self.uses("Reads", "Clock")
        self.assertIn("time", eo.precheck("demo", "Reads")["flags"])
        self.assertRegex(eo.describe("demo/Reads"), r"^WILL_BE_BLOCKED \(time\)")

    def test_an_example_without_companions_reports_none(self):
        self.java("demo", "Alone")
        result = eo.precheck("demo", "Alone")
        self.assertNotIn("companions", result)
        self.assertNotIn("compiled with", eo.describe("demo/Alone"))

    def test_sibling_names_in_comments_strings_or_redeclared_do_not_count(self):
        self.java("demo", "Book", "class Book { String title; }\n")
        self.java("demo", "Owns", "class Owns {\n  record Book(String t) {}\n  public static void main(String[] a) {\n"
                                  "    // unlike Book.java\n    System.out.println(\"Book\" + new Book(\"x\"));\n  }\n}\n")
        self.assertIsNone(eo.precheck("demo", "Owns")["status"])

    def test_missing_source(self):
        self.assertEqual(eo.precheck("demo", "Nope")["status"], "MISSING_SOURCE")


# --- generate: blocked examples never reach Docker ------------------------------------

TIMED = ('class Timed {\n    public static void main(String[] args) {\n'
         '        long start = System.nanoTime();\n        System.out.println(System.nanoTime() - start);\n    }\n}\n')


class GenerateBlockingTest(Sandbox):
    """generate with the container layer replaced by fakes: every compile and run is recorded,
    and any real docker call (subprocess) fails the test."""

    def setUp(self):
        super().setUp()
        self.compiled, self.ran = [], []

        def fake_compile(java_file, work_dir, companions=()):
            self.compiled.append(java_file.stem)
            self.compiled_with = [c.name for c in companions]
            return {"exit": 0, "timed_out": False, "stdout": b"", "stderr": b"", "classes": work_dir / "classes"}

        def fake_run(main_class, classes, cpus, extra_props):
            self.ran.append(main_class)
            return {"exit": 0, "timed_out": False, "stdout": b"hi\n", "stderr": b"", "truncated": False}

        for name, value in {"compile_example": fake_compile, "run_variant": fake_run,
                            "verify_image": lambda: "test-jdk",
                            "cleanup_leftover_containers": lambda: None}.items():
            patcher = mock.patch.object(eo, name, value)
            patcher.start()
            self.addCleanup(patcher.stop)
        for name in ("run", "Popen"):
            patcher = mock.patch.object(subprocess, name, side_effect=AssertionError("docker called"))
            patcher.start()
            self.addCleanup(patcher.stop)
        self.lesson("loops", tr="{{Hello.java}}\n\n{{Timed.java}}", en="{{Hello.java}}\n\n{{Timed.java}}")
        self.java("loops", "Hello")
        self.java("loops", "Timed", TIMED)

    def generate(self, *specs):
        with redirect_stdout(io.StringIO()) as out:
            eo.cmd_generate(list(specs))
        return out.getvalue()

    def record(self, key):
        return next(r for r in eo.load_results() if eo.record_key(r) == key)

    def test_a_companion_is_compiled_hashed_noted_and_shown_for_review(self):
        day = self.java("loops", "Day", "enum Day { MON }\n")
        self.java("loops", "Usage", "class Usage {\n  public static void main(String[] a) {\n"
                                    "    System.out.println(Day.MON);\n  }\n}\n")
        self.assertIn("[compiled with: Day.java]", eo.describe("loops/Usage"))
        self.generate("loops/Usage")
        self.assertEqual(self.compiled, ["Usage"])
        self.assertEqual(self.compiled_with, ["Day.java"])
        self.assertEqual(set(self.ran), {"Usage"})
        record = self.record("loops/Usage")
        self.assertEqual(record["status"], "GENERATED")
        self.assertEqual(record["companions"], {"Day.java": sha(day.read_bytes())})
        report = (eo.OUT_ROOT / "report.md").read_text(encoding="utf-8")
        self.assertIn(f"Companion: `Day.java` (sha256 `{sha(day.read_bytes())}`)", report)
        self.assertIn("enum Day { MON }", report)
        rows = eo.read_review_sheet_unchecked(eo.OUT_ROOT / "review.tsv")
        self.assertIn("compiled with: Day.java", rows[0]["note"])
        self.assertEqual(rows[0]["decision"], "")

    def test_a_blocking_flag_in_a_companion_stops_compiling(self):
        self.java("loops", "Clock", "class Clock { long now() { return System.nanoTime(); } }\n")
        self.java("loops", "Reads", "class Reads {\n  public static void main(String[] a) {\n"
                                    "    System.out.println(new Clock().now());\n  }\n}\n")
        self.generate("loops/Reads")
        self.assertEqual(self.compiled, [])
        self.assertEqual(self.record("loops/Reads")["status"], "CONTRACT_BLOCKED")

    def test_a_blocked_example_is_neither_compiled_nor_run(self):
        self.assertRegex(eo.describe("loops/Timed"), r"^WILL_BE_BLOCKED \(time\)")
        out = self.generate("loops/Timed")
        self.assertEqual(self.compiled, [])
        self.assertEqual(self.ran, [])
        self.assertRegex(out, r"CONTRACT_BLOCKED\s+loops/Timed")
        record = self.record("loops/Timed")
        self.assertEqual(record["status"], "CONTRACT_BLOCKED")
        self.assertNotIn("compile", record)
        self.assertNotIn("runs", record)

    def test_the_reason_and_status_are_kept_in_results_and_report_and_off_the_sheet(self):
        self.generate("loops/Timed")
        self.assertIn("time", self.record("loops/Timed")["flags"])
        report = (eo.OUT_ROOT / "report.md").read_text(encoding="utf-8")
        self.assertRegex(report, r"- \*\*Timed\*\* -- CONTRACT_BLOCKED; flags: `time` \(blocking\)")
        self.assertIn("0 generated, 1 blocked or not run", report)
        rows = eo.read_review_sheet_unchecked(eo.OUT_ROOT / "review.tsv")
        self.assertEqual(rows, [])

    def test_no_out_is_staged_or_published_and_an_existing_one_is_untouched(self):
        published = eo.EXAMPLES / "loops/Timed.out"
        published.write_bytes(b"published bytes\n")
        stale = eo.STAGING / "loops/Timed.out"
        stale.parent.mkdir(parents=True)
        stale.write_bytes(b"staged by an older run\n")
        manifest = eo.MANIFEST.read_bytes()

        self.generate("loops/Timed")

        self.assertEqual(published.read_bytes(), b"published bytes\n")
        self.assertFalse(stale.exists())
        self.assertEqual(eo.MANIFEST.read_bytes(), manifest)
        with self.assertRaisesRegex(eo.ReviewError, "not GENERATED"):
            eo.plan_promotion("loops/Timed", self.record("loops/Timed"), set())

    def test_a_runnable_example_still_compiles_once_and_runs_every_variant(self):
        self.generate("loops/Hello", "loops/Timed")
        self.assertEqual(self.compiled, ["Hello"])
        self.assertEqual(self.ran, ["Hello"] * len(eo.VARIANTS))
        record = self.record("loops/Hello")
        self.assertEqual(record["status"], "GENERATED")
        self.assertEqual([r["variant"] for r in record["runs"]], [v[0] for v in eo.VARIANTS])
        self.assertEqual((eo.STAGING / "loops/Hello.out").read_bytes(), b"hi\n")
        self.assertEqual([r["key"] for r in eo.read_review_sheet_unchecked(eo.OUT_ROOT / "review.tsv")],
                         ["loops/Hello"])
        self.assertEqual(self.record("loops/Timed")["status"], "CONTRACT_BLOCKED")

    def test_an_array_printed_as_text_is_neither_compiled_nor_run(self):
        self.java("loops", "Arr", "class Arr {\n    public static void main(String[] args) {\n"
                                  "        int[] numbers = {1, 2};\n"
                                  "        System.out.println(\"numbers: \" + numbers);\n    }\n}\n")
        self.generate("loops/Arr", "loops/Hello")
        self.assertEqual(self.compiled, ["Hello"])
        self.assertEqual(self.ran, ["Hello"] * len(eo.VARIANTS))
        record = self.record("loops/Arr")
        self.assertEqual(record["status"], "CONTRACT_BLOCKED")
        self.assertIn("identity-text", record["flags"])
        self.assertFalse((eo.STAGING / "loops/Arr.out").exists())

    def test_a_nested_array_printed_with_arrays_to_string_is_neither_compiled_nor_run(self):
        self.java("loops", "Grid", "import java.util.Arrays;\nclass Grid {\n"
                                   "    public static void main(String[] args) {\n"
                                   "        int[][] grid = {{1, 2}, {3, 4}};\n"
                                   "        System.out.println(Arrays.toString(grid));\n    }\n}\n")
        self.generate("loops/Grid", "loops/Hello")
        self.assertEqual(self.compiled, ["Hello"])
        self.assertEqual(self.ran, ["Hello"] * len(eo.VARIANTS))
        record = self.record("loops/Grid")
        self.assertEqual(record["status"], "CONTRACT_BLOCKED")
        self.assertIn("identity-text", record["flags"])
        self.assertFalse((eo.STAGING / "loops/Grid.out").exists())

    def test_a_default_locale_decimal_scanner_read_is_neither_compiled_nor_run(self):
        self.java("loops", "Height", "import java.util.Scanner;\nclass Height {\n"
                                     "    public static void main(String[] args) {\n"
                                     "        Scanner sc = new Scanner(\"5.6\");\n"
                                     "        System.out.println(sc.nextDouble());\n    }\n}\n")
        self.generate("loops/Height", "loops/Hello")
        self.assertEqual(self.compiled, ["Hello"])
        self.assertEqual(self.ran, ["Hello"] * len(eo.VARIANTS))
        record = self.record("loops/Height")
        self.assertEqual(record["status"], "CONTRACT_BLOCKED")
        self.assertIn("scanner-locale", record["flags"])
        self.assertFalse((eo.STAGING / "loops/Height.out").exists())

    def test_a_relative_file_example_compiles_once_and_runs_every_variant(self):
        self.java("loops", "Notes", file_program('        Files.writeString(Path.of("notes.txt"), "hi");\n'
                                                 '        System.out.println(Files.readString(Path.of("notes.txt")));\n'
                                                 '        Files.deleteIfExists(Path.of("notes.txt"));').replace("class F", "class Notes"))
        self.generate("loops/Notes")
        self.assertEqual(self.compiled, ["Notes"])
        self.assertEqual(self.ran, ["Notes"] * len(eo.VARIANTS))
        record = self.record("loops/Notes")
        self.assertEqual(record["status"], "GENERATED")
        self.assertIn("local-file", record["flags"])
        rows = eo.read_review_sheet_unchecked(eo.OUT_ROOT / "review.tsv")
        self.assertIn("empty working directory", rows[0]["note"])

    def test_a_file_example_that_leaves_the_working_directory_is_neither_compiled_nor_run(self):
        self.java("loops", "Hosts", file_program('        System.out.println(Files.readString(Path.of("/etc/hosts")));')
                  .replace("class F", "class Hosts"))
        self.generate("loops/Hosts", "loops/Hello")
        self.assertEqual(self.compiled, ["Hello"])
        record = self.record("loops/Hosts")
        self.assertEqual(record["status"], "CONTRACT_BLOCKED")
        self.assertIn("cwd-path", record["flags"])

    def test_a_blocking_pattern_only_in_a_comment_still_runs(self):
        self.java("loops", "Hello", HELLO.format(name="Hello", text="hi").replace(
            "class Hello", "// System.nanoTime() would differ per run\nclass Hello"))
        self.generate("loops/Hello")
        self.assertEqual(self.compiled, ["Hello"])
        self.assertEqual(self.record("loops/Hello")["status"], "GENERATED")


# --- --topic and --dry-run ------------------------------------------------------------

class TopicAndDryRunTest(Sandbox):

    def setUp(self):
        super().setUp()
        self.lesson("loops", tr="{{A.java}}\n\n{{B.java}}\n\n{{A.java}}\n\n{{Shell.sh}}",
                    en="{{B.java}}\n\n{{C.java}}\n\n{{A.java}}")
        self.lesson("other", tr="{{D.java}}", en="{{D.java}}")
        for name in "ABCD":
            self.java("loops" if name != "D" else "other", name)

    def test_topic_expands_to_java_embeds_tr_order_first_without_duplicates(self):
        self.assertEqual(eo.topic_specs("loops"), ["loops/A", "loops/B", "loops/C"])

    def test_multiple_topics_and_explicit_entries_are_merged_in_order(self):
        self.assertEqual(eo.expand_specs(["other/D", "loops/C"], ["loops", "other"]),
                         ["other/D", "loops/C", "loops/A", "loops/B"])

    def test_unknown_or_malformed_topic_and_empty_selection_abort(self):
        with self.assertRaises(eo.ReviewError):
            eo.expand_specs([], ["no-such-lesson"])
        with self.assertRaises(eo.ReviewError):
            eo.expand_specs([], ["../etc"])
        with self.assertRaises(eo.ReviewError):
            eo.expand_specs([], [])
        with self.assertRaises(eo.ReviewError):
            eo.expand_specs(["loops"], [])
        self.assertIn("unknown lesson", self.abort(eo.cmd_generate, [], ["no-such-lesson"], True))

    def test_dry_run_lists_without_running_or_writing_anything(self):
        self.java("loops", "B", 'class B { public static void main(String[] a) { new java.util.Scanner(System.in); } }')
        self.java("loops", "C", "record C(int x) {}")
        before = snapshot(self.root)
        out = io.StringIO()
        with mock.patch.object(subprocess, "run", side_effect=AssertionError("docker called")), \
                mock.patch.object(subprocess, "Popen", side_effect=AssertionError("docker called")), \
                redirect_stdout(out):
            eo.cmd_generate([], ["loops"], True)
        self.assertEqual(snapshot(self.root), before)
        text = out.getvalue()
        self.assertRegex(text, r"WILL_RUN\s+loops/A")
        self.assertRegex(text, r"WILL_BE_BLOCKED \(stdin\)\s+loops/B")
        self.assertRegex(text, r"NO_MAIN\s+loops/C")
        self.assertIn("nothing was run or written", text)

    def test_generate_refuses_to_overwrite_a_damaged_review_sheet(self):
        (eo.OUT_ROOT / "review.tsv").write_text("not a sheet\n", encoding="utf-8")
        with mock.patch.object(subprocess, "run", side_effect=AssertionError("docker called")):
            self.assertIn("not a valid review sheet", self.abort(eo.cmd_generate, [], ["loops"], False))


# --- results merging ------------------------------------------------------------------

class SaveResultsTest(Sandbox):

    def test_another_lessons_staged_results_and_decisions_are_kept(self):
        first = self.generated("loops", "A", b"a\n")
        eo.write_review_sheet(eo.save_results([first]))
        sheet = eo.OUT_ROOT / "review.tsv"
        sheet.write_text(sheet.read_text().replace(f"{first['out_sha256']}\t\t", f"{first['out_sha256']}\tapprove\t"))

        second = self.generated("other", "D", b"d\n")
        results = eo.save_results([second])
        eo.write_review_sheet(results)

        self.assertEqual([eo.record_key(r) for r in results], ["loops/A", "other/D"])
        self.assertTrue((eo.STAGING / "loops/A.out").exists())
        rows = {r["key"]: r for r in eo.read_review_sheet_unchecked(sheet)}
        self.assertEqual(rows["loops/A"]["decision"], "approve")
        self.assertEqual(rows["other/D"]["decision"], "")

    def test_rerun_replaces_in_place_and_drops_a_no_longer_generated_staged_file(self):
        eo.save_results([self.generated("loops", "A", b"a\n"), self.generated("loops", "B", b"b\n")])
        results = eo.save_results([{"slug": "loops", "name": "A", "java": "x", "status": "NONDETERMINISTIC"}])
        self.assertEqual([(eo.record_key(r), r["status"]) for r in results],
                         [("loops/A", "NONDETERMINISTIC"), ("loops/B", "GENERATED")])
        self.assertFalse((eo.STAGING / "loops/A.out").exists())
        self.assertTrue((eo.STAGING / "loops/B.out").exists())

    def test_a_regenerated_output_needs_a_new_decision(self):
        record = self.generated("loops", "A", b"a\n")
        eo.write_review_sheet(eo.save_results([record]))
        sheet = eo.OUT_ROOT / "review.tsv"
        sheet.write_text(sheet.read_text().replace("\t\t\n", "\tapprove\t\n"))
        eo.write_review_sheet(eo.save_results([self.generated("loops", "A", b"changed\n")]))
        self.assertEqual(eo.read_review_sheet_unchecked(sheet)[0]["decision"], "")


class RiskNoteTest(Sandbox):

    def test_risk_note_is_shown_but_never_a_decision(self):
        record = self.generated("loops", "M", b"Caught: ConcurrentModificationException\n")
        record["flags"] = ["fail-fast"]
        self.results(record)
        results = eo.save_results([record])
        eo.write_review_sheet(results)
        eo.write_report(results, "test")

        row = eo.read_review_sheet_unchecked(eo.OUT_ROOT / "review.tsv")[0]
        self.assertEqual(row["decision"], "")
        self.assertIn("best-effort", row["note"])
        self.assertIn("best-effort", (eo.OUT_ROOT / "report.md").read_text(encoding="utf-8"))
        self.assertIn("no decision", self.abort(eo.cmd_promote_review, eo.OUT_ROOT / "review.tsv", "cdurgun"))
        self.assertFalse((eo.EXAMPLES / "loops/M.out").exists())

    def test_a_reviewers_own_note_is_kept_on_regeneration(self):
        record = self.generated("loops", "M", b"x\n")
        record["flags"] = ["fail-fast"]
        eo.write_review_sheet(eo.save_results([record]))
        sheet = eo.OUT_ROOT / "review.tsv"
        cols = sheet.read_text(encoding="utf-8").splitlines()[1].split("\t")
        cols[3], cols[4] = "reject", "lesson text says it always throws"
        sheet.write_text(eo.REVIEW_HEADER + "\n" + "\t".join(cols) + "\n", encoding="utf-8")
        eo.write_review_sheet(eo.save_results([record]))
        row = eo.read_review_sheet_unchecked(sheet)[0]
        self.assertEqual((row["decision"], row["note"]), ("reject", "lesson text says it always throws"))


# --- promote --review -----------------------------------------------------------------

class CompileCompanionsTest(Sandbox):

    def test_only_the_example_and_its_companions_reach_the_compiler(self):
        java = self.java("demo", "Usage")
        day = self.java("demo", "Day", "enum Day { MON }\n")
        self.java("demo", "Unrelated")
        calls = []

        def fake_container(docker, command, timeout, name):
            calls.append(command)
            return {"exit": 0, "timed_out": False, "stdout": b"", "stderr": b""}

        work = eo.WORK / "demo__Usage"
        with mock.patch.object(eo, "run_container", fake_container):
            eo.compile_example(java, work, [day])
        self.assertEqual(sorted(p.name for p in (work / "src").iterdir()), ["Day.java", "Usage.java"])
        self.assertEqual(calls[0][-2:], ["/src/Usage.java", "/src/Day.java"])


class PromoteCompanionsTest(Sandbox):

    def setUp(self):
        super().setUp()
        self.day = self.java("loops", "Day", "enum Day { MON }\n")
        self.a = self.generated("loops", "A", b"a\n")
        self.a["companions"] = {"Day.java": sha(self.day.read_bytes())}
        self.results(self.a)
        self.sheet_path = self.sheet("\t".join(["loops", "A", self.a["out_sha256"], "approve", ""]))

    def test_the_manifest_row_records_the_companion_hash(self):
        with redirect_stdout(io.StringIO()):
            eo.cmd_promote_review(self.sheet_path, "cdurgun")
        row = eo.MANIFEST.read_text(encoding="utf-8").splitlines()[1].split("\t")
        self.assertEqual(len(row), len(eo.MANIFEST_HEADER.split("\t")))
        self.assertEqual(row[-1], f"Day.java:{sha(self.day.read_bytes())}")

    def test_a_row_without_companions_keeps_the_column_empty(self):
        self.a.pop("companions")
        self.results(self.a)
        with redirect_stdout(io.StringIO()):
            eo.cmd_promote_review(self.sheet_path, "cdurgun")
        row = eo.MANIFEST.read_text(encoding="utf-8").splitlines()[1].split("\t")
        self.assertEqual((len(row), row[-1]), (len(eo.MANIFEST_HEADER.split("\t")), ""))

    def assert_refused(self, expected):
        before = snapshot(self.root)
        self.assertIn(expected, self.abort(eo.cmd_promote_review, self.sheet_path, "cdurgun"))
        self.assertEqual(snapshot(self.root), before)

    def test_a_changed_companion_stops_the_promotion(self):
        self.day.write_text("enum Day { MON, TUE }\n", encoding="utf-8")
        self.assert_refused("companion Day.java changed")

    def test_a_deleted_companion_stops_the_promotion(self):
        self.day.unlink()
        self.assert_refused("companion Day.java changed")

    def test_a_manifest_with_the_old_header_stops_the_promotion(self):
        eo.MANIFEST.write_text(eo.MANIFEST_HEADER.rsplit("\t", 1)[0] + "\n", encoding="utf-8")
        self.assert_refused("must be exactly the header")


class RealManifestCompanionsTest(unittest.TestCase):
    """Runs on the real repository: the Java test can only compare hashes, so this is what
    notices a published example whose companions are not all recorded."""

    def rows(self):
        lines = (Path(__file__).resolve().parent / "manifest.tsv").read_text(encoding="utf-8").splitlines()
        self.assertEqual(lines[0], eo.MANIFEST_HEADER)
        return [line.split("\t") for line in lines[1:] if line.strip()]

    def test_every_row_has_every_column(self):
        for row in self.rows():
            self.assertEqual(len(row), 11, row[:2])

    def test_recorded_companions_match_what_the_source_needs_today(self):
        for row in self.rows():
            recorded = [entry.split(":")[0] for entry in row[10].split(",") if entry]
            result = eo.precheck(row[0], row[1])
            self.assertIsNone(result["status"], row[:2])
            self.assertEqual(result.get("companions", []), recorded, row[:2])


class PromoteReviewTest(Sandbox):

    def setUp(self):
        super().setUp()
        self.a = self.generated("loops", "A", b"1 2 3 \n")
        self.b = self.generated("loops", "B", b"b\n\n")
        self.results(self.a, self.b)

    def row(self, record, decision, note="", out_sha=None):
        return "\t".join([record["slug"], record["name"], out_sha or record["out_sha256"], decision, note])

    def assert_aborts_without_writing(self, sheet, expected):
        before = snapshot(self.root)
        message = self.abort(eo.cmd_promote_review, sheet, "cdurgun")
        self.assertIn(expected, message)
        self.assertEqual(snapshot(self.root), before)

    def test_approve_and_reject_rows(self):
        sheet = self.sheet(self.row(self.a, "approve"), self.row(self.b, "reject", "not what the lesson shows"))
        out = io.StringIO()
        with redirect_stdout(out):
            eo.cmd_promote_review(sheet, "cdurgun")
        self.assertEqual((eo.EXAMPLES / "loops/A.out").read_bytes(), b"1 2 3 \n")
        self.assertFalse((eo.EXAMPLES / "loops/B.out").exists())
        manifest = eo.MANIFEST.read_text().splitlines()
        self.assertEqual(len(manifest), 2)
        self.assertTrue(manifest[1].startswith(f"loops\tA\t{self.a['java_sha256']}\t{self.a['out_sha256']}\t"))
        self.assertIn("\tapproved\tcdurgun\t", manifest[1])
        self.assertIn("REJECTED loops/B -- not what the lesson shows", out.getvalue())

    def test_all_rejected_writes_nothing(self):
        sheet = self.sheet(self.row(self.a, "reject"), self.row(self.b, "reject"))
        before = snapshot(self.root)
        with redirect_stdout(io.StringIO()):
            eo.cmd_promote_review(sheet, "cdurgun")
        self.assertEqual(snapshot(self.root), before)

    def test_missing_decision(self):
        self.assert_aborts_without_writing(self.sheet(self.row(self.a, "approve"), self.row(self.b, "")),
                                           "loops/B: no decision")

    def test_invalid_decision(self):
        for bad in ("Approve", "ok", "approve ", "yes"):
            self.assert_aborts_without_writing(self.sheet(self.row(self.a, "approve"), self.row(self.b, bad)),
                                               "invalid decision")

    def test_duplicate_row(self):
        self.assert_aborts_without_writing(
            self.sheet(self.row(self.a, "approve"), self.row(self.b, "reject"), self.row(self.a, "reject")),
            "appears more than once")

    def test_unknown_example(self):
        ghost = dict(self.a, name="Ghost")
        self.assert_aborts_without_writing(self.sheet(self.row(self.a, "approve"), self.row(ghost, "approve")),
                                           "loops/Ghost: not a GENERATED example")

    def test_example_that_is_no_longer_generated(self):
        self.results(self.a, dict(self.b, status="NONDETERMINISTIC"))
        self.assert_aborts_without_writing(self.sheet(self.row(self.a, "approve"), self.row(self.b, "reject")),
                                           "loops/B: not a GENERATED example")

    def test_malformed_tsv(self):
        for broken in ([self.row(self.a, "approve").replace("\t", " ", 1)],          # 4 columns
                       [self.row(self.a, "approve") + "\textra"],                     # 6 columns
                       ["", self.row(self.a, "approve")],                             # blank line
                       [self.row(self.a, "approve").replace(self.a["out_sha256"], "abc")]):
            self.assert_aborts_without_writing(self.sheet(*broken), "line ")
        self.assert_aborts_without_writing(self.sheet(self.row(self.a, "approve"), header="slug\texample"),
                                           "header")
        missing = eo.OUT_ROOT / "missing.tsv"
        self.assertIn("does not exist", self.abort(eo.cmd_promote_review, missing, "cdurgun"))

    def test_sheet_hash_differs_from_generated_output(self):
        self.assert_aborts_without_writing(
            self.sheet(self.row(self.a, "approve", out_sha=sha(b"something else\n")), self.row(self.b, "reject")),
            "review.tsv out_sha256 does not match")

    def test_staged_file_changed_after_review(self):
        (eo.STAGING / "loops/A.out").write_bytes(b"1 2 3\n")
        self.assert_aborts_without_writing(self.sheet(self.row(self.a, "approve"), self.row(self.b, "reject")),
                                           "staged .out no longer matches")

    def test_java_changed_after_generation(self):
        (eo.EXAMPLES / "loops/A.java").write_text("class A {}\n")
        self.assert_aborts_without_writing(self.sheet(self.row(self.a, "approve"), self.row(self.b, "reject")),
                                           "the .java changed")

    def test_already_promoted(self):
        (eo.EXAMPLES / "loops/A.out").write_bytes(b"1 2 3 \n")
        self.assert_aborts_without_writing(self.sheet(self.row(self.a, "approve"), self.row(self.b, "reject")),
                                           "already promoted")

    def test_every_problem_is_reported_and_one_bad_row_blocks_the_good_ones(self):
        self.assert_aborts_without_writing(
            self.sheet(self.row(self.a, "approve"), self.row(self.b, "maybe"), self.row(dict(self.a, name="X"), "")),
            "invalid decision")
        message = self.abort(eo.cmd_promote_review,
                             self.sheet(self.row(self.a, "approve"), self.row(self.b, "maybe"),
                                        self.row(dict(self.a, name="X"), "")), "cdurgun")
        self.assertIn("loops/B", message)
        self.assertIn("loops/X", message)
        self.assertFalse((eo.EXAMPLES / "loops/A.out").exists())

    def test_reviewer_is_required(self):
        message = self.abort(eo.cmd_promote_review, self.sheet(self.row(self.a, "approve")), " ")
        self.assertIn("--reviewer", message)

    def test_a_failed_write_is_rolled_back(self):
        sheet = self.sheet(self.row(self.a, "approve"), self.row(self.b, "approve"))
        before = snapshot(self.root)
        real_write = Path.write_bytes

        def fail_on_b(path, data):
            if path.name == "B.out":
                raise OSError("disk full")
            return real_write(path, data)

        with mock.patch.object(Path, "write_bytes", fail_on_b), self.assertRaises(OSError):
            eo.cmd_promote_review(sheet, "cdurgun")
        self.assertEqual(snapshot(self.root), before)


# --- the explicit promote form keeps working ------------------------------------------

class LegacyPromoteTest(Sandbox):

    def test_explicit_entries_still_promote_byte_for_byte(self):
        record = self.generated("loops", "A", b"1 2 3 4 \n")
        self.results(record)
        with redirect_stdout(io.StringIO()):
            eo.cmd_promote(["loops/A"], "cdurgun")
        self.assertEqual((eo.EXAMPLES / "loops/A.out").read_bytes(), b"1 2 3 4 \n")
        self.assertEqual(len(eo.MANIFEST.read_text().splitlines()), 2)

    def test_explicit_entries_are_all_or_nothing(self):
        self.results(self.generated("loops", "A", b"a\n"))
        before = snapshot(self.root)
        self.assertIn("loops/B is not GENERATED", self.abort(eo.cmd_promote, ["loops/A", "loops/B"], "cdurgun"))
        self.assertEqual(snapshot(self.root), before)

    def test_results_written_before_this_change_still_load(self):
        # Pilot-era records: no depends_on, no new statuses.
        record = self.generated("loops", "A", b"a\n")
        record.pop("out_matches_raw_stdout")
        self.results(record)
        with redirect_stdout(io.StringIO()):
            eo.cmd_promote(["loops/A"], "cdurgun")
        self.assertTrue((eo.EXAMPLES / "loops/A.out").exists())


class LocaleFormatMethodReferenceTest(unittest.TestCase):

    def test_case_conversion_method_references_are_flagged(self):
        for source in ["names.stream().map(String::toUpperCase).toList();",
                       "Function<String, String> f = String::toLowerCase;",
                       "opt.map(String :: toUpperCase);"]:
            flags = flags_of(source)
            self.assertIn("locale-format", flags, source)
            self.assertFalse(eo.BLOCKING_FLAGS.intersection(flags), source)

    def test_locale_independent_forms_are_not_flagged(self):
        for source in ["s.toUpperCase(Locale.ROOT);", "s.toLowerCase(Locale.ROOT);",
                       "chars.map(Character::toUpperCase);", "names.map(MyString::toUpperCase);",
                       "names.map(String::toUpperCaseFirst);", "names.map(String::valueOf);"]:
            self.assertNotIn("locale-format", flags_of(source), source)

    def test_existing_locale_format_matches_are_unchanged(self):
        for source in ['String.format("%d", n)', 'System.out.printf("%s%n", s);', '"%s".formatted(s)',
                       "s.toUpperCase();", "s.toLowerCase();", 'String s = "x"; // or String.format']:
            self.assertIn("locale-format", flags_of(source), source)
        self.assertNotIn("locale-format", eo.BLOCKING_FLAGS)

    def test_the_real_examples(self):
        def flags(spec):
            return eo.precheck(*spec.split("/"))["flags"]

        self.assertNotIn("locale-format", flags("introduction-to-generics/TypeSafetyCompileTimeCheckExample"))
        self.assertIn("locale-format", flags("introduction-to-generics/GenericBoxClassExample"))
        for spec in ["collectors/ToListToSetExample", "optional/OptionalMapFlatMapExample",
                     "terminal-operations/ToListToArrayExample"]:
            self.assertIn("locale-format", flags(spec), spec)


WAIVED_SOURCE = ('import java.util.HashMap;\nimport java.util.Map;\n\nclass W {\n'
                 '    public static void main(String[] args) {\n'
                 '        Map<String, Integer> m = new HashMap<>();\n        m.put("a", 1);\n'
                 '        System.out.println(m.get("a"));\n    }\n}\n')


class ContractWaiverTest(Sandbox):

    def pin(self, slug="lesson", name="W", source=WAIVED_SOURCE, flag="hash-order", path=None, digest=None):
        java = self.java(slug, name, source)
        waiver = {"flag": flag, "path": path or str(java.relative_to(self.root)),
                  "java_sha256": digest or sha(java.read_bytes()), "reason": "lookup-only map, reviewed"}
        patcher = mock.patch.object(eo, "CONTRACT_WAIVERS", {(slug, name): waiver})
        patcher.start()
        self.addCleanup(patcher.stop)
        return java

    def test_the_pinned_file_runs_with_the_flag_shown_as_waived(self):
        self.pin()
        flags = eo.precheck("lesson", "W")["flags"]
        self.assertNotIn("hash-order", flags)
        self.assertIn("hash-order" + eo.WAIVED_SUFFIX, flags)
        self.assertNotIn("hash-order" + eo.WAIVED_SUFFIX, eo.BLOCKING_FLAGS)
        self.assertRegex(eo.describe("lesson/W"), r"^WILL_RUN\s.*hash-order:waived")

    def test_any_change_to_the_file_brings_the_block_back(self):
        java = self.pin()
        java.write_text(WAIVED_SOURCE + "// edited\n", encoding="utf-8")
        self.assertEqual(eo.blocking_flags(eo.precheck("lesson", "W")["flags"]), ["hash-order"])
        self.assertRegex(eo.describe("lesson/W"), r"^WILL_BE_BLOCKED \(hash-order\)")

    def test_another_example_slug_or_path_is_not_waived(self):
        self.pin(digest=sha(WAIVED_SOURCE.encode()))
        self.java("other", "W", WAIVED_SOURCE)
        self.java("lesson", "V", WAIVED_SOURCE.replace("class W", "class V"))
        self.assertEqual(eo.blocking_flags(eo.precheck("other", "W")["flags"]), ["hash-order"])
        self.assertEqual(eo.blocking_flags(eo.precheck("lesson", "V")["flags"]), ["hash-order"])
        self.pin(path="src/main/resources/examples/lesson/Elsewhere.java")
        self.assertEqual(eo.blocking_flags(eo.precheck("lesson", "W")["flags"]), ["hash-order"])

    def test_only_the_named_flag_is_waived(self):
        self.pin(source=WAIVED_SOURCE.replace('m.put("a", 1);', 'm.put("a", new Random().nextInt());'))
        flags = eo.precheck("lesson", "W")["flags"]
        self.assertEqual(eo.blocking_flags(flags), ["random"])
        self.assertIn("hash-order" + eo.WAIVED_SUFFIX, flags)
        self.pin(flag="random")
        self.assertEqual(eo.blocking_flags(eo.precheck("lesson", "W")["flags"]), ["hash-order"])

    def test_an_example_with_companions_is_never_waived(self):
        java = self.pin()
        data = java.read_bytes()
        flags = eo.contract_flags(data.decode())
        rel = str(java.relative_to(self.root))
        self.assertEqual(eo.apply_waiver("lesson", "W", rel, data, flags, ["Helper.java"]), flags)
        self.assertIn("hash-order" + eo.WAIVED_SUFFIX, eo.apply_waiver("lesson", "W", rel, data, flags))

    def test_the_reason_reaches_the_review_note_and_report(self):
        self.pin()
        record = self.generated("lesson", "W", b"1\n")
        record["flags"] = eo.precheck("lesson", "W")["flags"]
        results = eo.save_results([record])
        eo.write_review_sheet(results)
        eo.write_report(results, "test")
        row = eo.read_review_sheet_unchecked(eo.OUT_ROOT / "review.tsv")[0]
        self.assertEqual(row["decision"], "")
        self.assertIn("NOTE hash-order:waived", row["note"])
        self.assertIn("lookup-only map, reviewed", row["note"])
        self.assertIn("lookup-only map, reviewed", (eo.OUT_ROOT / "report.md").read_text(encoding="utf-8"))

    def test_selftest_passes_for_the_pinned_file_and_fails_for_a_stale_pin(self):
        self.pin()
        with redirect_stdout(io.StringIO()) as out:
            self.assertEqual(eo.waiver_selftest(), 0)
        self.assertEqual(out.getvalue().count("PASS"), 2, out.getvalue())
        self.pin(digest="0" * 64)
        with redirect_stdout(io.StringIO()) as out:
            self.assertEqual(eo.waiver_selftest(), 1)
        self.assertIn("FAIL waiver lesson/W: pinned sha256 lifts", out.getvalue())
        self.assertIn("PASS waiver lesson/W: changed bytes bring hash-order BLOCK back", out.getvalue())


class RealContractWaiverTest(unittest.TestCase):

    def test_only_collection_type_safety_is_waived_and_only_for_hash_order(self):
        self.assertEqual(set(eo.CONTRACT_WAIVERS), {("generics-with-collections", "CollectionTypeSafetyExample")})
        self.assertEqual(eo.CONTRACT_WAIVERS[("generics-with-collections", "CollectionTypeSafetyExample")]["flag"],
                         "hash-order")

    def test_the_real_examples(self):
        self.assertRegex(eo.describe("generics-with-collections/CollectionTypeSafetyExample"),
                         r"^WILL_RUN\s.*hash-order:waived")
        for name in ["DiamondOperatorInferenceExample", "GenericCollectionApisExample",
                     "PracticalWordFrequencyExample"]:
            self.assertRegex(eo.describe(f"generics-with-collections/{name}"),
                             r"^WILL_BE_BLOCKED \(hash-order\)", name)

    def test_the_real_waiver_selftest_passes(self):
        with redirect_stdout(io.StringIO()) as out:
            self.assertEqual(eo.waiver_selftest(), 0, out.getvalue())


class StagingLocationTest(unittest.TestCase):
    """Staged, not yet promoted outputs must survive `mvn clean` and never be committed."""

    def test_staging_is_outside_the_maven_build_directory(self):
        target = (eo.ROOT / "target").resolve()
        for path in (eo.OUT_ROOT, eo.WORK, eo.STAGING):
            self.assertNotIn(target, path.resolve().parents, path)
            self.assertNotEqual(target, path.resolve(), path)
        self.assertEqual(eo.OUT_ROOT, eo.WORK.parent)
        self.assertEqual(eo.OUT_ROOT, eo.STAGING.parent)

    def test_maven_clean_is_not_configured_to_delete_staging(self):
        # maven-clean-plugin deletes target/ plus any configured <filesets>.
        pom = (eo.ROOT / "pom.xml").read_text(encoding="utf-8")
        self.assertNotIn(eo.OUT_ROOT.name, pom)

    def test_staging_is_git_ignored(self):
        probe = eo.STAGING / "some-topic" / "Example.out"
        result = subprocess.run(["git", "-C", str(eo.ROOT), "check-ignore", "-q", "--no-index", str(probe)],
                                capture_output=True)
        if result.returncode == 128:
            self.skipTest("not a git checkout")
        self.assertEqual(0, result.returncode, "staging must be listed in .gitignore")


if __name__ == "__main__":
    unittest.main()
