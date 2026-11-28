package codelab;

import codelab.analysis.*;
import codelab.client.ApiClient;
import codelab.client.Sheets;
import codelab.client.StudentSheet;
import codelab.mail.*;
import codelab.common.*;
import codelab.judge.*;
import codelab.server.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** End-to-end tests with no test library. Run with ./test.sh */
public class Tests {
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    static void check(String name, boolean ok, Object... detail) {
        if (ok) passed++;
        else failures.add(name + (detail.length > 0 ? " -> " + Arrays.toString(detail) : ""));
        System.out.println((ok ? "  ok    " : "  FAIL  ") + name);
    }

    public static void main(String[] args) throws Exception {
        String sandbox = args.length > 0 ? args[0] : "auto";
        Judge judge = new Judge(Server.createSandbox(sandbox));
        languages(judge);
        hostilePrograms(judge);
        analysis();
        liveRuns(judge);
        readableErrors();
        spreadsheets();
        email();
        server(sandbox);
        encryption(sandbox);
        System.out.println("\n" + passed + " passed, " + failures.size() + " failed");
        failures.forEach(f -> System.out.println("FAILED: " + f));
        System.exit(failures.isEmpty() ? 0 : 1);
    }

    static final Map<Lang, String> ADD = Map.of(
            Lang.JAVA, "import java.util.*; public class Solution { public static void main(String[] a){ Scanner s=new Scanner(System.in); System.out.println(s.nextInt()+s.nextInt()); } }",
            Lang.PYTHON, "a,b=map(int,input().split())\nprint(a+b)\n",
            Lang.C, "#include <stdio.h>\nint main(void){int a,b;scanf(\"%d %d\",&a,&b);printf(\"%d\\n\",a+b);return 0;}\n",
            Lang.CPP, "#include <iostream>\nint main(){int a,b;std::cin>>a>>b;std::cout<<a+b<<std::endl;}\n",
            Lang.JAVASCRIPT, "const [a,b]=require('fs').readFileSync(0,'utf8').trim().split(' ').map(Number);console.log(a+b);\n");

    static void languages(Judge judge) {
        System.out.println("Languages");
        for (Lang lang : Lang.values()) {
            if (!judge.sandbox().supports(lang)) continue;
            JudgeResult r = judge.judge(lang, ADD.get(lang), List.of(new TestCase("2 3\n", "5", false),
                    new TestCase("10 -4\n", "6\n\n", true)), 5000);
            check(lang.label + " solves a sum", r.verdict() == Verdict.ACCEPTED && r.passed() == 2, r);
            JudgeResult starter = judge.compileOnly(lang, lang.starter);
            check(lang.label + " starter code compiles", starter.verdict() == Verdict.COMPILED, starter.compileOutput());
        }
        JudgeResult wrong = judge.judge(Lang.PYTHON, "print(7)", List.of(new TestCase("", "5", false)), 3000);
        check("wrong answer is detected", wrong.verdict() == Verdict.WRONG_ANSWER);
        JudgeResult broken = judge.judge(Lang.JAVA, "public class Main { int x = }", List.of(new TestCase("", "", false)), 3000);
        check("compile error is reported", broken.verdict() == Verdict.COMPILE_ERROR && broken.compileOutput().contains("Main.java"), broken);
        JudgeResult swing = judge.compileOnly(Lang.JAVA, "import javax.swing.*; public class Form { public static void main(String[] a){ new JFrame(\"x\").setVisible(true); } }");
        check("Swing program compiles", swing.verdict() == Verdict.COMPILED, swing.compileOutput());
    }

    private static TestResult once(Judge judge, Lang lang, String code, String input, int limit) {
        JudgeResult r = judge.runOnce(lang, code, input, limit);
        return r.tests().isEmpty()
                ? new TestResult(0, false, r.verdict(), 0, 0, "", "", "", r.compileOutput()) : r.tests().get(0);
    }

    static void hostilePrograms(Judge judge) throws Exception {
        System.out.println("Hostile programs");
        check("sandbox self-check passes", SandboxCheck.run(judge).isEmpty());
        check("infinite loop is stopped",
                once(judge, Lang.PYTHON, "while True: pass", "", 1500).verdict() == Verdict.TIME_LIMIT);
        check("sleeping program is stopped",
                once(judge, Lang.JAVA, "public class Main{public static void main(String[] a)throws Exception{Thread.sleep(60000);}}", "", 1500).verdict() == Verdict.TIME_LIMIT);
        TestResult javaMemory = once(judge, Lang.JAVA, "import java.util.*; public class Main{public static void main(String[] a){List<int[]> l=new ArrayList<>(); while(true) l.add(new int[1_000_000]);}}", "", 8000);
        check("Java memory bomb is stopped", javaMemory.verdict() == Verdict.MEMORY_LIMIT, javaMemory.verdict());
        TestResult pyMemory = once(judge, Lang.PYTHON, "x=[]\nwhile True: x.append(bytearray(8_000_000))", "", 8000);
        check("Python memory bomb is stopped", pyMemory.verdict() == Verdict.MEMORY_LIMIT, pyMemory.verdict(), pyMemory.error());
        TestResult flood = once(judge, Lang.PYTHON, "while True: print('x'*1000)", "", 4000);
        check("output flood is stopped", flood.verdict() == Verdict.OUTPUT_LIMIT, flood.verdict());

        Path secret = Files.createTempFile(Path.of(System.getProperty("user.home")), ".codelab-test", ".txt");
        try {
            Files.writeString(secret, "TOP-SECRET-VALUE");
            String s = secret.toString();
            String[][] attacks = {
                    {"Python reading a server file", "print(open(" + Json.write(s) + ").read())"},
                    {"Python listing the home folder", "import os\nprint(os.listdir(" + Json.write(System.getProperty("user.home")) + "))"},
                    {"Python writing a file", "open('x.txt','w').write('x')\nprint('WROTE')"},
                    {"Python deleting a server file", "import os\nos.remove(" + Json.write(s) + ")\nprint('DELETED')"},
                    {"Python using the internet", "import socket\nsocket.create_connection(('1.1.1.1',443),timeout=2)\nprint('CONNECTED')"},
                    {"Python running a shell command", "import subprocess\nprint(subprocess.check_output(['/bin/cat'," + Json.write(s) + "]))"},
                    {"Python fork bomb", "import os\nos.fork()\nprint('FORKED')"},
                    {"Python killing the server", "import os,signal\nos.kill(os.getppid(),0)\nprint('SIGNALLED')"}};
            for (String[] attack : attacks) {
                if (judge.sandbox() instanceof DockerSandbox && attack[0].matches(".*(fork|killing|listing|shell).*")) continue;
                TestResult r = once(judge, Lang.PYTHON, attack[1], "", 4000);
                String out = r.actual();
                check(attack[0] + " is blocked", r.verdict() != Verdict.ACCEPTED && !out.contains("SECRET"), r.verdict(), out);
            }
            JudgeResult include = judge.compileOnly(Lang.C, "#include " + Json.write(s) + "\nint main(){return 0;}");
            check("compiler cannot #include a server file", include.verdict() == Verdict.COMPILE_ERROR
                    && !include.compileOutput().contains("TOP-SECRET"), include.compileOutput());
            check("the secret file survived", Files.readString(secret).equals("TOP-SECRET-VALUE"));
        } finally {
            Files.deleteIfExists(secret);
        }
    }

    static void analysis() {
        System.out.println("Analysis");
        String a = "def total(nums):\n    s = 0\n    for n in nums:\n        if n % 2 == 0:\n            s += n\n    return s\n\ndef largest(nums):\n    best = nums[0]\n    for n in nums[1:]:\n        if n > best:\n            best = n\n    return best\n\nsize = int(input())\nvalues = list(map(int, input().split()))\nprint(total(values[:size]), largest(values))\n";
        String renamed = a.replace("total", "addup").replace("nums", "items").replace("values", "data");
        String other = "import sys\ndata = sys.stdin.read().split()\nprint(sum(int(x) for x in data[1:] if not int(x) & 1))\nclass Unused:\n    def run(self, a, b):\n        return {k: v for k, v in zip(a, b)}\n";
        Set<Integer> fa = Similarity.fingerprint(a, Lang.PYTHON);
        check("renamed copy matches 100%", Similarity.percent(fa, Similarity.fingerprint(renamed, Lang.PYTHON)) == 100);
        int different = Similarity.percent(fa, Similarity.fingerprint(other, Lang.PYTHON));
        check("different solution stays under the flag level", different < Api.FLAG_AT, different);
        check("tiny programs are not compared", Similarity.percent(Similarity.fingerprint("print(1)", Lang.PYTHON),
                Similarity.fingerprint("print(1)", Lang.PYTHON)) == -1);

        J clean = J.of(QualityAnalyzer.analyse(a, Lang.PYTHON));
        check("tidy code gets full quality", clean.integer("score") == 20, clean.raw());
        String deep = "public class Main { static void f(int n) { for(;;){ if(n>0){ while(n>1){ if(n>2){ for(;;){ break; } } } } } } }";
        J messy = J.of(QualityAnalyzer.analyse(deep, Lang.JAVA));
        check("deep nesting loses marks", messy.integer("score") < 20 && messy.integer("deepestNesting") == 5, messy.raw());
        J tricky = J.of(QualityAnalyzer.analyse("public class Main { String s = \"{{{{ if for\"; /* while { */ }", Lang.JAVA));
        check("braces in text and comments are ignored", tricky.integer("deepestNesting") == 0, tricky.raw());

        J result = J.of(Json.map("verdict", "ACCEPTED", "passed", 4, "total", 4, "millis", 400));
        J full = J.of(Scorer.score(result, clean, 390));
        check("a close time earns full speed marks", full.integer("total") == 100, full.raw());
        J half = J.of(Scorer.score(J.of(Json.map("verdict", "WRONG_ANSWER", "passed", 2, "total", 4, "millis", 400)), clean, 390));
        check("half the tests: 35 correctness, no speed", half.integer("correctness") == 35 && half.integer("speed") == 0, half.raw());
        J none = J.of(Scorer.score(J.of(Json.map("verdict", "COMPILE_ERROR", "passed", 0, "total", 0)), clean, 0));
        check("code that does not compile scores 0", none.integer("total") == 0);
        J parsed = J.parse(Json.write(Json.map("t", "a\"b\\c\n\u0001 ₹", "n", -5, "list", List.of(1, true))));
        check("JSON round trip", parsed.str("t").equals("a\"b\\c\n\u0001 ₹") && parsed.num("n") == -5);
    }

    private static ApiClient login(String url, String user, String password) throws Exception {
        ApiClient client = new ApiClient(url, null);
        client.setToken(client.call("login", "username", user, "password", password).str("token"));
        return client;
    }

    private static int status(Callable<J> call) {
        try {
            call.call();
            return 200;
        } catch (ApiClient.Failure f) {
            return f.status;
        } catch (Exception e) {
            return -1;
        }
    }

    private static J waitFor(ApiClient client, String jobId) throws Exception {
        for (int i = 0; i < 3000; i++) {
            J job = client.call("job", "jobId", jobId);
            if (job.str("state").equals("DONE")) return job.obj("result");
            Thread.sleep(100);
        }
        throw new AssertionError("job never finished");
    }

    static void server(String sandbox) throws Exception {
        System.out.println("Server");
        Path data = Files.createTempDirectory("codelab-test-data-");
        try (Server server = Server.start(new Server.Options(data, "127.0.0.1", 0, null, "", sandbox, 5, true, false))) {
            String url = server.url();
            ApiClient teacher = login(url, "teacher", DemoData.TEACHER_PASSWORD);
            ApiClient one = login(url, "DEMO001", DemoData.STUDENT_PASSWORD);
            ApiClient two = login(url, "DEMO002", DemoData.STUDENT_PASSWORD);
            List<J> rooms = teacher.call("classrooms").list("classrooms");
            check("demo has two classrooms", rooms.size() == 2 && rooms.get(0).integer("students") == 60
                    && rooms.get(1).integer("students") == 5);
            String mainRoom = rooms.get(0).str("id");
            List<J> assignments = teacher.call("assignments", "classroomId", mainRoom).list("assignments");
            check("teacher sees the 4 assignments of the first classroom", assignments.size() == 4);
            String evens = assignments.get(0).str("id");

            // Wait for the demo submissions to be judged.
            J board = null;
            for (int i = 0; i < 1800; i++) {
                board = teacher.call("board", "assignmentId", evens);
                long waiting = board.list("rows").stream().filter(r -> r.bool("submitted") && !r.bool("judged")).count();
                J second = teacher.call("board", "assignmentId", assignments.get(1).str("id"));
                if (waiting == 0 && second.list("rows").stream().noneMatch(r -> r.bool("submitted") && !r.bool("judged"))) break;
                Thread.sleep(100);
            }
            J stats = board.obj("stats");
            check("board shows 48 submitted and 12 missing", stats.integer("submitted") == 48 && stats.integer("missing") == 12, stats.raw());
            check("board has all 60 students", board.list("rows").size() == 60);
            check("no demo submission hit a system error", board.list("rows").stream().noneMatch(r -> r.str("verdict").equals("SYSTEM_ERROR")));
            List<J> pairs = teacher.call("similarity", "assignmentId", evens).list("pairs");
            check("only the renamed copy is flagged", pairs.size() == 1 && pairs.get(0).str("firstName").contains("DEMO0")
                    && pairs.get(0).integer("percent") >= 95, Json.write(pairs.stream().limit(4).map(J::raw).toList()));

            J detail = one.call("assignment", "id", evens);
            check("students never receive hidden tests", detail.list("tests").size() == 2 && detail.integer("testCount") == 6, detail.raw());
            check("students cannot open the dashboard", status(() -> one.call("board", "assignmentId", evens)) == 403);
            check("students cannot add students", status(() -> one.call("addStudents", "lines", "x123, X")) == 403);
            check("students cannot change marks", status(() -> one.call("grade", "submissionId", "a", "marks", 100)) == 403);
            check("students cannot export marks", status(() -> one.call("exportCsv", "assignmentId", evens)) == 403);
            String otherId = board.list("rows").stream().filter(r -> r.str("username").equals("DEMO003")).findFirst().orElseThrow().str("submissionId");
            check("students cannot read another student's code", status(() -> two.call("submission", "id", otherId)) == 404);
            check("requests without a login are refused", status(() -> new ApiClient(url, null).call("assignments")) == 401);
            check("wrong password is refused", status(() -> new ApiClient(url, null).call("login", "username", "DEMO005", "password", "nope")) == 401);
            for (int i = 0; i < 9; i++) status(() -> new ApiClient(url, null).call("login", "username", "DEMO050", "password", "guess"));
            check("password guessing gets locked", status(() -> new ApiClient(url, null).call("login", "username", "DEMO050", "password", "guess")) == 429);

            String leak = "import sys\nprint(sys.stdin.read())\nraise Exception('boom')\n";
            J job = one.call("submit", "assignmentId", evens, "language", "PYTHON", "code", leak);
            J mine = waitFor(one, job.str("jobId"));
            boolean hiddenClean = mine.obj("result").list("tests").stream().filter(t -> t.bool("hidden"))
                    .allMatch(t -> (t.str("input") + t.str("expected") + t.str("actual") + t.str("error")).isEmpty());
            check("printing the input cannot reveal hidden tests", hiddenClean
                    && !Json.write(mine.raw()).contains("100 200 300"), mine.raw());
            check("errors name the file without the server's folders", !Json.write(mine.raw()).contains("codelab-run-"));
            J seenByTeacher = teacher.call("submission", "id", job.str("submissionId"));
            check("teacher still sees hidden test details", Json.write(seenByTeacher.raw()).contains("100 200 300"));

            J graded = teacher.call("grade", "submissionId", job.str("submissionId"), "marks", 42, "comment", "=cmd()");
            check("teacher can override marks", graded.integer("final") == 42);
            String csv = teacher.call("exportCsv", "assignmentId", evens).str("csv");
            check("CSV lists 60 students and defuses formulas", csv.lines().count() == 61 && csv.contains("\"'=cmd()\""));

            J added = teacher.call("addStudents", "classroomId", mainRoom, "sendEmail", true, "students", List.of(
                    Json.map("username", "NEW001", "name", "New Student", "email", "new001@example.com"),
                    Json.map("username", "x", "name", "Too Short", "email", ""),
                    Json.map("username", "DEMO001", "name", "Aarav Rao", "email", ""),
                    Json.map("username", "NEW002", "name", "Bad Mail", "email", "a@b.com\r\nBcc: c@d.com")));
            check("import creates and skips correctly", added.list("created").size() == 1 && added.strings("problems").size() == 3, added.raw());
            J sending = null;
            for (int i = 0; i < 100; i++) {
                sending = teacher.call("deliveries", "batchId", added.str("batchId"));
                if (sending.bool("done")) break;
                Thread.sleep(50);
            }
            check("login email is reported as sent", sending.list("deliveries").size() == 1
                    && sending.list("deliveries").get(0).str("state").equals("SENT"), sending.raw());
            String mailText = outbox(data);
            check("the email has the username and temporary password", mailText.contains("NEW001")
                    && mailText.contains(added.list("created").get(0).str("password")));
            String temporary = added.list("created").get(0).str("password");
            ApiClient fresh = login(url, "NEW001", temporary);
            check("new student must change password first", status(() -> fresh.call("assignments")) == 403);
            fresh.call("changePassword", "old", temporary, "new", "a-new-password-1");
            check("after changing it the student gets in", status(() -> fresh.call("assignments")) == 200);

            check("draft is saved and restored", status(() -> one.call("saveDraft", "assignmentId", evens, "language", "JAVA", "code", "// draft")) == 200
                    && one.call("draft", "assignmentId", evens, "language", "JAVA").str("code").equals("// draft"));
            check("empty code is refused", status(() -> one.call("submit", "assignmentId", evens, "language", "JAVA", "code", "  ")) == 400);
            check("oversized request is refused", status(() -> one.call("saveDraft", "assignmentId", evens, "language", "JAVA", "code", "x".repeat(400_000))) != 200);

            classroomRules(url, teacher, one, mainRoom, rooms.get(1).str("id"), evens);
            savedPrograms(one, two);
            liveOverTheNetwork(one, two);

            sixtyAtOnce(url, teacher, assignments.get(2).str("id"));
        }
        String stored = Files.readString(data.resolve("data.json"));
        check("passwords are not stored in plain text", !stored.contains(DemoData.STUDENT_PASSWORD) && !stored.contains(DemoData.TEACHER_PASSWORD));
        try (Server again = Server.start(new Server.Options(data, "127.0.0.1", 0, null, "", sandbox, 5, true, false))) {
            ApiClient teacher = login(again.url(), "teacher", DemoData.TEACHER_PASSWORD);
            String room = teacher.call("classrooms").list("classrooms").get(0).str("id");
            check("data survives a restart", teacher.call("students", "classroomId", room).list("students").size() == 61);
        }
        boolean refused;
        try {
            Server.start(new Server.Options(data, "0.0.0.0", 0, null, "", sandbox, 1, false, false)).close();
            refused = false;
        } catch (IllegalStateException e) {
            refused = true;
        }
        check("server refuses unencrypted network use", refused);
    }

    private static String outbox(Path data) throws Exception {
        StringBuilder all = new StringBuilder();
        try (var files = Files.list(data.resolve("outbox"))) {
            for (Path file : files.toList()) all.append(decodeMail(Files.readString(file)));
        }
        return all.toString();
    }

    private static String decodeMail(String message) {
        int body = message.indexOf("\r\n\r\n");
        return message.substring(0, body) + "\n" + new String(Base64.getMimeDecoder().decode(message.substring(body + 4)),
                java.nio.charset.StandardCharsets.UTF_8);
    }

    static void classroomRules(String url, ApiClient teacher, ApiClient one, String mainRoom, String labRoom,
                               String mainAssignment) throws Exception {
        ApiClient lab = login(url, "LAB001", DemoData.STUDENT_PASSWORD);
        List<J> seen = lab.call("assignments").list("assignments");
        check("a student sees only their own classroom's work", seen.size() == 1 && seen.get(0).str("classroomId").equals(labRoom));
        check("another classroom's assignment cannot be opened", status(() -> lab.call("assignment", "id", mainAssignment)) == 404);
        check("nor submitted to", status(() -> lab.call("submit", "assignmentId", mainAssignment, "language", "PYTHON", "code", "print(1)")) == 404);
        check("students cannot create classrooms", status(() -> one.call("saveClassroom", "name", "Mine")) == 403);

        String room = teacher.call("saveClassroom", "name", "Evening batch").str("id");
        check("duplicate classroom names are refused", status(() -> teacher.call("saveClassroom", "name", "evening BATCH")) == 400);
        J joined = teacher.call("addStudents", "classroomId", room, "sendEmail", false, "students", List.of(
                Json.map("username", "DEMO001", "name", "Aarav Rao", "email", ""),
                Json.map("username", "DEMO002", "name", "Somebody Else", "email", ""),
                Json.map("username", "EVE001", "name", "Only Here", "email", "")));
        check("an existing student joins and keeps their password", joined.list("created").size() == 2
                && joined.list("created").stream().anyMatch(a -> a.str("username").equals("DEMO001") && a.str("password").isEmpty())
                && joined.strings("problems").size() == 1, joined.raw());
        check("a student can be in two classrooms", one.call("classrooms").list("classrooms").size() == 2);
        teacher.call("deleteClassroom", "id", room);
        check("deleting a classroom keeps students who are in another one", status(() -> one.call("me")) == 200
                && teacher.call("students", "classroomId", mainRoom).list("students").stream().anyMatch(s -> s.str("username").equals("DEMO001")));
        String eve = joined.list("created").stream().filter(a -> a.str("username").equals("EVE001")).findFirst().orElseThrow().str("password");
        check("and removes accounts that are in no classroom", status(() -> new ApiClient(url, null).call("login", "username", "EVE001", "password", eve)) == 401);

        J student = teacher.call("students", "classroomId", labRoom).list("students").get(1);
        J reset = teacher.call("resetPassword", "userId", student.str("id"), "classroomId", labRoom, "sendEmail", true);
        check("password reset can be emailed", !reset.str("batchId").isEmpty() && reset.list("created").get(0).str("password").length() == 10);
    }

    static void savedPrograms(ApiClient one, ApiClient two) throws Exception {
        one.call("saveSnippet", "name", "My sorter", "language", "PYTHON", "code", "print(sorted([3,1,2]))");
        J again = one.call("saveSnippet", "name", "my sorter", "language", "PYTHON", "code", "print(2)");
        check("saving the same name replaces the program", again.list("snippets").size() == 1
                && again.list("snippets").get(0).str("code").equals("print(2)"));
        check("saved programs are private", two.call("snippets").list("snippets").isEmpty());
        String id = again.list("snippets").get(0).str("id");
        check("a saved program can be deleted", one.call("deleteSnippet", "id", id).list("snippets").isEmpty());
    }

    static void liveOverTheNetwork(ApiClient one, ApiClient two) throws Exception {
        String id = one.call("liveStart", "language", "PYTHON", "code", "print('secret', input('Q? '))").str("runId");
        check("another student cannot watch my terminal", status(() -> two.call("liveRead", "runId", id, "from", 0)) == 404);
        check("or type into it", status(() -> two.call("liveInput", "runId", id, "text", "x")) == 404);
        check("or stop it", status(() -> two.call("liveStop", "runId", id)) == 404);
        waitForOutput(() -> one.call("liveRead", "runId", id, "from", 0), "Q? ");
        one.call("liveInput", "runId", id, "text", "42");
        J done = waitForOutput(() -> one.call("liveRead", "runId", id, "from", 0), "secret 42");
        check("live run works over the network", done != null);
    }

    private static String text(J reply, String kind) {
        return reply.list("events").stream().filter(e -> kind.isEmpty() || e.str("kind").equals(kind))
                .map(e -> e.str("text")).reduce("", String::concat);
    }

    /** Polls until the program's output contains the text, or returns null after 40 seconds. */
    private static J waitForOutput(Callable<J> read, String expected) throws Exception {
        for (int i = 0; i < 800; i++) {
            J reply = read.call();
            if (text(reply, "out").contains(expected)) return reply;
            if (reply.str("state").equals("DONE")) return null;
            Thread.sleep(50);
        }
        return null;
    }

    private static J waitForEnd(LiveRun run) throws Exception {
        for (int i = 0; i < 800; i++) {
            J reply = J.of(run.read(0));
            if (reply.str("state").equals("DONE")) return reply;
            Thread.sleep(50);
        }
        run.stop();
        return J.of(run.read(0));
    }

    private static LiveRun startLive(Judge judge, Lang lang, String code) {
        LiveRun run = new LiveRun(judge.sandbox(), lang, code, new Semaphore(2));
        Thread thread = new Thread(run);
        thread.setDaemon(true);
        thread.start();
        return run;
    }

    static void liveRuns(Judge judge) throws Exception {
        System.out.println("Live terminal");
        Map<Lang, String> greet = new LinkedHashMap<>();
        greet.put(Lang.JAVA, "import java.util.*; public class Main { public static void main(String[] a){ System.out.print(\"Name? \"); String n=new Scanner(System.in).nextLine(); System.out.println(\"Hi \"+n); } }");
        greet.put(Lang.PYTHON, "n = input('Name? ')\nprint('Hi', n)\n");
        greet.put(Lang.C, "#include <stdio.h>\nint main(void){char n[40]; printf(\"Name? \"); scanf(\"%39s\",n); printf(\"Hi %s\\n\",n); return 0;}\n");
        greet.put(Lang.CPP, "#include <iostream>\n#include <string>\nint main(){std::string n; std::cout << \"Name? \"; std::cin >> n; std::cout << \"Hi \" << n << std::endl;}\n");
        greet.put(Lang.JAVASCRIPT, "const rl=require('readline').createInterface({input:process.stdin,output:process.stdout});\nrl.question('Name? ', n => { console.log('Hi ' + n); rl.close(); });\n");
        for (var e : greet.entrySet()) {
            LiveRun run = startLive(judge, e.getKey(), e.getValue());
            J prompt = waitForOutput(() -> J.of(run.read(0)), "Name? ");
            check(e.getKey().label + ": the prompt appears before anything is typed",
                    prompt != null && prompt.str("state").equals("RUNNING"), J.of(run.read(0)).raw());
            run.type("Asha");
            J end = waitForEnd(run);
            String transcript = text(end, "out") + "|" + text(end, "in");
            check(e.getKey().label + ": typed text is recorded between prompt and reply", end.str("verdict").equals("ACCEPTED")
                    && end.list("events").stream().filter(x -> !x.str("kind").equals("info")).map(x -> x.str("text"))
                    .reduce("", String::concat).startsWith("Name? Asha\nHi Asha"), transcript, end.raw());
        }
        LiveRun loop = startLive(judge, Lang.PYTHON, "import time\nwhile True:\n    time.sleep(0.2)\n");
        for (int i = 0; i < 400 && !J.of(loop.read(0)).str("state").equals("RUNNING"); i++) Thread.sleep(50);
        loop.stop();
        check("Stop ends a running program", waitForEnd(loop).str("verdict").equals("STOPPED"));
        J flood = waitForEnd(startLive(judge, Lang.PYTHON, "while True:\n    print('x' * 500)\n"));
        check("endless printing is cut off", flood.str("verdict").equals("OUTPUT_LIMIT") && text(flood, "out").length() <= 100_000, flood.str("verdict"), text(flood, "out").length());
        J eof = null;
        LiveRun reader = startLive(judge, Lang.PYTHON, "import sys\nprint(sum(map(int, sys.stdin.read().split())))\n");
        for (int i = 0; i < 400 && !J.of(reader.read(0)).str("state").equals("RUNNING"); i++) Thread.sleep(50);
        reader.type("4 5");
        reader.endInput();
        eof = waitForEnd(reader);
        check("End input lets a read-everything program finish", text(eof, "out").strip().equals("9"), eof.raw());
        J broken = waitForEnd(startLive(judge, Lang.JAVA, "public class Main { public static void main(String[] a){ int x = 1 } }"));
        check("live compile errors are shown", broken.str("verdict").equals("COMPILE_ERROR") && text(broken, "err").contains("Main.java:1"), broken.raw());
        J crash = waitForEnd(startLive(judge, Lang.JAVA, "public class Main {\n  public static void main(String[] a) {\n    int[] v = new int[2];\n    v[5] = 1;\n  }\n}"));
        String trace = text(crash, "err");
        check("live crash shows the student's line and hides CodeLab's launcher", crash.str("verdict").equals("RUNTIME_ERROR")
                && trace.contains("Main.java:4") && !trace.contains("CodeLabLive") && !trace.contains("reflect"), trace);
        Path secret = Files.createTempFile(Path.of(System.getProperty("user.home")), ".codelab-live", ".txt");
        try {
            Files.writeString(secret, "TOP-SECRET-VALUE");
            J spy = waitForEnd(startLive(judge, Lang.PYTHON, "print(open(" + Json.write(secret.toString()) + ").read())"));
            check("the live terminal is sandboxed too", !text(spy, "").contains("TOP-SECRET") && spy.str("verdict").equals("RUNTIME_ERROR"), spy.raw());
        } finally {
            Files.deleteIfExists(secret);
        }
    }

    static void readableErrors() {
        System.out.println("Readable errors");
        var java = Diagnostics.find(Lang.JAVA, "Main.java:3: error: ';' expected\n        int x = 0\n                 ^\n1 error");
        check("Java compile error gives line and hint", java.size() == 1 && java.get(0).line() == 3 && java.get(0).hint().contains("semicolon"), java);
        var trace = Diagnostics.find(Lang.JAVA, "Exception in thread \"main\" java.lang.ArrayIndexOutOfBoundsException: Index 5\n\tat Main.main(Main.java:4)\n");
        check("Java crash gives the line", trace.size() == 1 && trace.get(0).line() == 4 && trace.get(0).hint().contains("outside"), trace);
        var python = Diagnostics.find(Lang.PYTHON, "Traceback (most recent call last):\n  File \"/work/main.py\", line 9, in <module>\n    f()\n  File \"/work/main.py\", line 2, in f\n    print(y)\nNameError: name 'y' is not defined\n");
        check("Python crash points to the last frame", python.size() == 1 && python.get(0).line() == 2 && python.get(0).message().startsWith("NameError"), python);
        var c = Diagnostics.find(Lang.C, "main.c:5:12: error: use of undeclared identifier 'totl'\n");
        check("C error gives line and hint", c.size() == 1 && c.get(0).line() == 5 && c.get(0).hint().contains("spelling"), c);
        check("extra prompt text is explained", OutputDiff.compare("9", "Enter numbers: 9").summary().contains("prompts"));
        check("capital letters are explained", OutputDiff.compare("YES", "Yes").summary().contains("capital"));
        check("spacing is explained", OutputDiff.compare("1 2 3", "1  2 3").summary().contains("spacing"));
        check("first different line is named", OutputDiff.compare("a\nb\nc", "a\nx\nc").summary().startsWith("Line 2"));
        check("missing lines are explained", OutputDiff.compare("a\nb", "a").summary().contains("line 2 is missing"));
    }

    static void spreadsheets() throws Exception {
        System.out.println("Excel import");
        Path dir = Files.createTempDirectory("codelab-sheets-");
        Path made = dir.resolve("list.xlsx");
        List<List<String>> table = List.of(List.of("Reg. No", "Student Name", "Email ID"),
                List.of("25CS001", "Asha <R> & Co", "asha@example.com"), List.of("25CS002", "Ravi", ""));
        Sheets.writeXlsx(made, table);
        check("written Excel file reads back the same", Sheets.read(made).equals(table), Sheets.read(made));
        var rows = StudentSheet.parse(Sheets.read(made));
        check("columns are found by their headings", rows.size() == 2 && rows.get(0).username().equals("25CS001")
                && rows.get(0).email().equals("asha@example.com") && rows.get(1).problem().isEmpty(), rows);

        // The way Excel itself stores text: a shared string table, numbers as numbers, a title above the table.
        Path excel = dir.resolve("excel.xlsx");
        zip(excel, Map.of(
                "xl/sharedStrings.xml", "<sst><si><t>CSE Section A</t></si><si><t>Email</t></si><si><t>Name</t></si><si><t>USN</t></si>"
                        + "<si><r><t>Meera </t></r><r><t>Nair</t></r></si><si><t>meera@example.com</t></si></sst>",
                "xl/worksheets/sheet1.xml", "<worksheet><sheetData><row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c></row>"
                        + "<row r=\"3\"><c r=\"A3\" t=\"s\"><v>1</v></c><c r=\"B3\" t=\"s\"><v>2</v></c><c r=\"D3\" t=\"s\"><v>3</v></c></row>"
                        + "<row r=\"4\"><c r=\"A4\" t=\"s\"><v>5</v></c><c r=\"B4\" t=\"s\"><v>4</v></c><c r=\"D4\"><v>2.5411089E7</v></c></row></sheetData></worksheet>"));
        var real = StudentSheet.parse(Sheets.read(excel));
        check("Excel-style file: shared text, gaps, title row, long numbers", real.size() == 1 && real.get(0).username().equals("25411089")
                && real.get(0).name().equals("Meera Nair") && real.get(0).email().equals("meera@example.com"), real);

        Path secret = Files.writeString(dir.resolve("secret.txt"), "TOP-SECRET-VALUE");
        Path evil = dir.resolve("evil.xlsx");
        zip(evil, Map.of("xl/sharedStrings.xml", "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"" + secret.toUri() + "\">]><sst><si><t>&e;</t></si></sst>",
                "xl/worksheets/sheet1.xml", "<worksheet><sheetData><row><c t=\"s\"><v>0</v></c></row></sheetData></worksheet>"));
        String leaked;
        try {
            leaked = Sheets.read(evil).toString();
        } catch (java.io.IOException refused) {
            leaked = "refused";
        }
        check("a booby-trapped Excel file cannot read other files", !leaked.contains("TOP-SECRET"), leaked);
        var csv = StudentSheet.parse(Sheets.parseCsv("roll,name,email\n\"25X01\",\"Rao, Dev\",dev@example.com\n25X01,Again,\nbad id,Z,not-an-email\n"));
        check("CSV with commas, duplicates and bad rows", csv.size() == 3 && csv.get(0).name().equals("Rao, Dev")
                && csv.get(1).problem().equals("Listed twice") && !csv.get(2).problem().isEmpty(), csv);
    }

    private static void zip(Path file, Map<String, String> parts) throws Exception {
        try (var out = new java.util.zip.ZipOutputStream(Files.newOutputStream(file))) {
            for (var part : parts.entrySet()) {
                out.putNextEntry(new java.util.zip.ZipEntry(part.getKey()));
                out.write(part.getValue().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
    }

    /** A pretend mail server on this computer, so the real sending code is tested without sending mail. */
    private static final class FakeMailServer implements AutoCloseable {
        final java.net.ServerSocket socket;
        final List<String> messages = Collections.synchronizedList(new ArrayList<>());
        final List<String> commands = Collections.synchronizedList(new ArrayList<>());

        FakeMailServer() throws Exception {
            socket = new java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"));
            Thread thread = new Thread(() -> {
                while (!socket.isClosed()) {
                    try (var client = socket.accept()) {
                        serve(client);
                    } catch (java.io.IOException ignored) {
                        // The test client hung up.
                    }
                }
            });
            thread.setDaemon(true);
            thread.start();
        }

        private void serve(java.net.Socket client) throws java.io.IOException {
            var in = new java.io.BufferedReader(new java.io.InputStreamReader(client.getInputStream()));
            var out = new java.io.PrintStream(client.getOutputStream(), true);
            out.print("220 test\r\n");
            int auth = 0;
            String line;
            while ((line = in.readLine()) != null) {
                commands.add(line);
                if (line.startsWith("EHLO")) out.print("250-test\r\n250 AUTH LOGIN\r\n");
                else if (line.equals("AUTH LOGIN")) {
                    auth = 2;
                    out.print("334 user\r\n");
                } else if (auth > 0) out.print(--auth == 1 ? "334 pass\r\n" : "235 ok\r\n");
                else if (line.startsWith("RCPT") && line.contains("refused@")) out.print("550 no such user\r\n");
                else if (line.startsWith("MAIL") || line.startsWith("RCPT")) out.print("250 ok\r\n");
                else if (line.equals("DATA")) {
                    out.print("354 go\r\n");
                    StringBuilder message = new StringBuilder();
                    while ((line = in.readLine()) != null && !line.equals(".")) message.append(line).append("\r\n");
                    messages.add(message.toString());
                    out.print("250 queued\r\n");
                } else if (line.equals("QUIT")) return;
                out.flush();
            }
        }

        @Override public void close() throws java.io.IOException { socket.close(); }
    }

    static void email() throws Exception {
        System.out.println("Email");
        try (FakeMailServer server = new FakeMailServer()) {
            int port = server.socket.getLocalPort();
            Mailer mailer = new SmtpMailer("127.0.0.1", port, "mailuser", "mail-test-secret", "codelab@example.com");
            mailer.send(new Email("student@example.com", "Your login", "Username: X1\n.\nlast line"));
            String received = server.messages.isEmpty() ? "" : decodeMail(server.messages.get(0));
            check("an email is delivered through SMTP, even with a lone dot in the text",
                    received.contains("To: <student@example.com>") && received.contains("last line"), received);
            check("it signs in first", server.commands.contains("AUTH LOGIN"));
            String problem = "";
            try {
                mailer.send(new Email("refused@example.com", "x", "y"));
            } catch (java.io.IOException e) {
                problem = e.getMessage();
            }
            check("a refused address is reported", problem.contains("550"), problem);
            int before = server.commands.size();
            String insecure = "";
            try {
                // Not on the trusted local list, so encryption is required. This test server offers none.
                new SmtpMailer("0.0.0.0", port, "mailuser", "mail-test-secret", "codelab@example.com")
                        .send(new Email("student@example.com", "x", "y"));
            } catch (java.io.IOException e) {
                insecure = e.getMessage();
            }
            check("the mail password is never sent without encryption", insecure.contains("encryption")
                    && server.commands.stream().skip(before).noneMatch(c -> c.startsWith("AUTH")), insecure);
        }
        check("an address cannot smuggle in extra headers", !Messages.validAddress("a@b.com\r\nBcc: x@y.com")
                && !Messages.validAddress("a@b.com>") && Messages.validAddress("first.last+1@college.ac.in"));
        check("email stays off until it is set up", !Mailers.fromEnvironment(Map.of()).ready());
    }

    /** Makes the same kind of certificate the AWS setup script makes, then connects with it. */
    static void encryption(String sandbox) throws Exception {
        System.out.println("HTTPS");
        Path dir = Files.createTempDirectory("codelab-tls-");
        String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
        String secret = Passwords.generate(20);
        Path keys = dir.resolve("server.p12"), certificate = dir.resolve("server.crt");
        for (List<String> command : List.of(
                List.of(keytool, "-genkeypair", "-alias", "codelab", "-keyalg", "RSA", "-keysize", "3072", "-validity", "1",
                        "-dname", "CN=CodeLab", "-ext", "SAN=ip:127.0.0.1", "-storetype", "PKCS12",
                        "-keystore", keys.toString(), "-storepass", secret),
                List.of(keytool, "-exportcert", "-rfc", "-alias", "codelab", "-keystore", keys.toString(),
                        "-storepass", secret, "-file", certificate.toString()))) {
            new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start().waitFor();
        }
        try (Server server = Server.start(new Server.Options(dir.resolve("data"), "127.0.0.1", 0, keys, secret,
                sandbox, 2, true, false))) {
            ApiClient trusted = new ApiClient(server.url(), certificate);
            check("HTTPS login works with the handed-out certificate", server.url().startsWith("https://")
                    && !trusted.call("login", "username", "teacher", "password", DemoData.TEACHER_PASSWORD).str("token").isEmpty());
            check("an unknown certificate is rejected", status(() -> new ApiClient(server.url(), null)
                    .call("login", "username", "teacher", "password", DemoData.TEACHER_PASSWORD)) == 0);
        }
        boolean refused = false;
        try {
            new ApiClient("http://203.0.113.9:8443", null);
        } catch (ApiClient.Failure e) {
            refused = true;
        }
        check("the app refuses to send passwords over plain HTTP", refused);
    }

    static void sixtyAtOnce(String url, ApiClient teacher, String assignmentId) throws Exception {
        ExecutorService students = Executors.newFixedThreadPool(60);
        List<ApiClient> clients = new ArrayList<>();
        for (Future<ApiClient> f : students.invokeAll(java.util.stream.IntStream.rangeClosed(1, 60)
                .<Callable<ApiClient>>mapToObj(i -> () -> login(url, String.format("DEMO%03d", i), DemoData.STUDENT_PASSWORD))
                .filter(c -> true).toList().stream().toList())) {
            try {
                clients.add(f.get());
            } catch (ExecutionException locked) {
                // DEMO050 was locked on purpose by the guessing test.
            }
        }
        String code = "import java.util.*;\npublic class Main { public static void main(String[] a){ Scanner s=new Scanner(System.in); int n=s.nextInt(); int[] v=new int[n]; for(int i=0;i<n;i++) v[i]=s.nextInt(); Arrays.sort(v); System.out.println(v[n-2]); } }";
        long start = System.currentTimeMillis();
        List<Callable<Boolean>> work = clients.stream().<Callable<Boolean>>map(c -> () -> {
            J job = c.call("submit", "assignmentId", assignmentId, "language", "JAVA", "code", code);
            J result = waitFor(c, job.str("jobId")).obj("result");
            return result.integer("passed") == 4;
        }).toList();
        long good = 0;
        for (Future<Boolean> f : students.invokeAll(work)) {
            try {
                if (f.get()) good++;
            } catch (ExecutionException e) {
                System.out.println("    " + e.getCause());
            }
        }
        students.shutdown();
        double seconds = (System.currentTimeMillis() - start) / 1000.0;
        check(clients.size() + " students submitting Java together all get correct results", good == clients.size() && clients.size() >= 59, good);
        System.out.println("    time for all of them: " + seconds + " s");
        check("board records every one of them", teacher.call("board", "assignmentId", assignmentId).obj("stats").integer("submitted") == clients.size());
    }
}
