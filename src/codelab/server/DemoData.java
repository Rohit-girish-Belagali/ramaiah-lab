package codelab.server;

import codelab.common.J;
import codelab.common.Json;
import codelab.common.Lang;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.*;

/**
 * Sample class of 60 fictional students for demonstrations. These passwords are public,
 * which is why the server only allows demo mode on the local computer.
 */
public final class DemoData {
    public static final String TEACHER_PASSWORD = "demo-teach-123";
    public static final String STUDENT_PASSWORD = "demo-pass-123";
    public static final int STUDENTS = 60;

    private DemoData() {}

    static void seed(Store store, Api api) {
        if (store.hasTeacher()) return;
        store.addUser("teacher", "Demo Teacher", true, Passwords.hash(TEACHER_PASSWORD), false);
        // One hash is reused here only to make the demo start quickly.
        String hash = Passwords.hash(STUDENT_PASSWORD);
        Classroom main = new Classroom(Store.newId(), "CSE 3A · Programming", System.currentTimeMillis() - 2000);
        Classroom second = new Classroom(Store.newId(), "CSE 3B · Lab", System.currentTimeMillis() - 1000);
        store.putClassroom(main);
        store.putClassroom(second);
        String[] first = {"Aarav", "Diya", "Kabir", "Meera", "Rohan", "Ananya", "Vihaan", "Isha", "Arjun", "Nisha",
                "Dev", "Priya", "Neel", "Sara", "Yash"};
        String[] last = {"Rao", "Shetty", "Iyer", "Nair"};
        List<User> students = new ArrayList<>();
        for (int i = 0; i < STUDENTS; i++) {
            User student = store.addUser(String.format("DEMO%03d", i + 1),
                    first[i % first.length] + " " + last[(i / first.length) % last.length], false, hash, false);
            student.email = student.username.toLowerCase(Locale.ROOT) + "@example.com";
            store.join(student, main.id);
            students.add(student);
        }
        for (int i = 0; i < 5; i++) {
            User student = store.addUser(String.format("LAB%03d", i + 1), first[i] + " Kumar", false, hash, false);
            student.email = student.username.toLowerCase(Locale.ROOT) + "@example.com";
            store.join(student, second.id);
        }
        long now = System.currentTimeMillis();
        long day = 86_400_000L;

        Assignment evens = add(store, main, "Sum of Even Numbers", """
                Read a number n, followed by n whole numbers. Print the sum of the even ones.

                Input
                The first line has n. The second line has n numbers separated by spaces.

                Output
                One number: the sum of all even values. Print 0 if there are none.

                Note: numbers can be negative.""", now + 3 * day, false, now - 5 * day, List.of(
                test("5\n1 2 3 4 5\n", "6", false), test("3\n7 9 11\n", "0", false),
                test("4\n-2 -4 3 8\n", "2", true), test("1\n0\n", "0", true),
                test("6\n100 200 300 400 500 601\n", "1500", true), test("5\n-1 -3 -5 -6 5\n", "-6", true)));

        Assignment palindrome = add(store, main, "Palindrome Check", """
                Read one line of text. Print YES if it reads the same forwards and backwards, otherwise NO.

                Ignore spaces, punctuation and the difference between capital and small letters.""",
                now - 3_600_000, false, now - 4 * day, List.of(
                test("Madam\n", "YES", false), test("hello\n", "NO", false),
                test("A man, a plan, a canal: Panama\n", "YES", true), test("Never odd or even\n", "YES", true),
                test("palindrome\n", "NO", true)));

        add(store, main, "Second Largest Number", """
                Read a number n, followed by n different whole numbers (n is at least 2).
                Print the second largest of them.""", now + 6 * day, false, now - day, List.of(
                test("5\n10 40 30 20 50\n", "40", false), test("2\n7 3\n", "3", false),
                test("4\n-8 -2 -9 -1\n", "-2", true), test("6\n1 2 3 4 5 6\n", "5", true)));

        add(store, second, "Warm-up: Add Two Numbers", """
                Read two whole numbers and print their sum.""", now + 4 * day, false, now - day, List.of(
                test("2 3\n", "5", false), test("-4 10\n", "6", true)));

        add(store, main, "Swing: Registration Form", """
                Build a Swing window that registers a student: name, roll number, branch and a Register button.
                Show a message when a field is empty. Your teacher reviews the window by hand.""",
                now + 9 * day, true, now - day / 2, List.of());

        List<String[]> evenSolutions = evenSolutions();
        for (int i = 1; i < 49; i++) {
            String[] pick = evenSolutions.get(variant(i, evenSolutions.size()));
            api.seed(new Submission(Store.newId(), evens.id, students.get(i).id, Lang.valueOf(pick[0]), pick[1],
                    now - (i * 47L % 90) * 3_600_000L / 2, false));
        }
        List<String[]> words = palindromeSolutions();
        for (int i = 0; i < 37; i++) {
            String[] pick = words.get(i % words.size());
            boolean late = i >= 33;
            api.seed(new Submission(Store.newId(), palindrome.id, students.get(i).id, Lang.valueOf(pick[0]), pick[1],
                    late ? now - 600_000 : now - 7_200_000 - i * 1_000_000L, late));
        }
        store.save();
        try {
            Files.writeString(store.directory().resolve("demo-accounts.txt"),
                    "Demo accounts (this computer only)\nTeacher : teacher / " + TEACHER_PASSWORD
                    + "\nStudents: DEMO001 to DEMO060 / " + STUDENT_PASSWORD + "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Mostly short answers and a few mistakes. The last two entries are one longer answer and a renamed copy. */
    private static int variant(int student, int count) {
        if (student == 17) return count - 2;
        if (student == 31) return count - 1;
        return (student * 7 + student / 5) % (count - 2);
    }

    private static List<String[]> evenSolutions() {
        return List.of(
                new String[] {"JAVA", """
                        import java.util.*;

                        public class Main {
                            public static void main(String[] args) {
                                Scanner in = new Scanner(System.in);
                                int n = in.nextInt();
                                long sum = 0;
                                for (int i = 0; i < n; i++) {
                                    int value = in.nextInt();
                                    if (value % 2 == 0) sum += value;
                                }
                                System.out.println(sum);
                            }
                        }
                        """},
                new String[] {"PYTHON", """
                        input()
                        numbers = map(int, input().split())
                        print(sum(x for x in numbers if x % 2 == 0))
                        """},
                new String[] {"JAVA", """
                        import java.util.Scanner;
                        import java.util.stream.IntStream;

                        public class Main {
                            public static void main(String[] args) {
                                Scanner scanner = new Scanner(System.in);
                                System.out.println(IntStream.range(0, scanner.nextInt())
                                        .map(i -> scanner.nextInt())
                                        .filter(v -> (v & 1) == 0)
                                        .sum());
                            }
                        }
                        """},
                new String[] {"CPP", """
                        #include <iostream>

                        int main() {
                            int n;
                            std::cin >> n;
                            long long answer = 0, x;
                            while (n-- > 0 && std::cin >> x) {
                                answer += (x % 2 == 0) ? x : 0;
                            }
                            std::cout << answer << std::endl;
                        }
                        """},
                // Wrong for negative numbers.
                new String[] {"PYTHON", """
                        n = int(input())
                        total = 0
                        values = input().split()
                        for i in range(n):
                            if int(values[i]) > 0 and int(values[i]) % 2 == 0:
                                total = total + int(values[i])
                        print(total)
                        """},
                new String[] {"C", """
                        #include <stdio.h>

                        int main(void) {
                            int count;
                            long total = 0;
                            if (scanf("%d", &count) != 1) return 1;
                            for (int index = 0; index < count; ++index) {
                                long current;
                                scanf("%ld", &current);
                                if (current % 2 == 0) {
                                    total = total + current;
                                }
                            }
                            printf("%ld\\n", total);
                            return 0;
                        }
                        """},
                // Does not compile.
                new String[] {"JAVA", """
                        public class Main {
                            public static void main(String[] args) {
                                int total = 0
                                System.out.println(total);
                            }
                        }
                        """},
                new String[] {"JAVASCRIPT", """
                        const parts = require('fs').readFileSync(0, 'utf8').trim().split(/\\s+/).map(Number);
                        const values = parts.slice(1, parts[0] + 1);
                        console.log(values.filter(v => v % 2 === 0).reduce((a, b) => a + b, 0));
                        """},
                // A longer answer, followed by the same answer with every name changed.
                new String[] {"JAVA", LONG_ANSWER},
                new String[] {"JAVA", LONG_ANSWER.replace("readValues", "loadItems").replace("sumOfEvens", "addEvenOnes")
                        .replace("values", "items").replace("total", "answer").replace("scanner", "keyboard")
                        .replace("count", "size").replace("index", "k")});
    }

    private static final String LONG_ANSWER = """
            import java.util.ArrayList;
            import java.util.List;
            import java.util.Scanner;

            public class Main {
                static List<Long> readValues(Scanner scanner, int count) {
                    List<Long> values = new ArrayList<>();
                    for (int index = 0; index < count; index++) {
                        if (scanner.hasNextLong()) {
                            values.add(scanner.nextLong());
                        }
                    }
                    return values;
                }

                static long sumOfEvens(List<Long> values) {
                    long total = 0;
                    for (long value : values) {
                        if (Math.floorMod(value, 2) == 0) {
                            total += value;
                        }
                    }
                    return total;
                }

                public static void main(String[] args) {
                    Scanner scanner = new Scanner(System.in);
                    int count = scanner.nextInt();
                    System.out.println(sumOfEvens(readValues(scanner, count)));
                }
            }
            """;

    private static List<String[]> palindromeSolutions() {
        return List.of(
                new String[] {"PYTHON", """
                        text = [c.lower() for c in input() if c.isalpha()]
                        print("YES" if text == text[::-1] else "NO")
                        """},
                new String[] {"JAVA", """
                        import java.util.*;

                        public class Main {
                            public static void main(String[] args) {
                                String line = new Scanner(System.in).nextLine();
                                String clean = line.toLowerCase().replaceAll("[^a-z]", "");
                                String back = new StringBuilder(clean).reverse().toString();
                                System.out.println(clean.equals(back) ? "YES" : "NO");
                            }
                        }
                        """},
                new String[] {"PYTHON", """
                        s = input().lower()
                        print("YES" if s == s[::-1] else "NO")
                        """});
    }

    private static codelab.judge.TestCase test(String input, String expected, boolean hidden) {
        return new codelab.judge.TestCase(input, expected, hidden);
    }

    private static Assignment add(Store store, Classroom classroom, String title, String description, long due, boolean gui, long created,
                                  List<codelab.judge.TestCase> tests) {
        Assignment a = new Assignment(Store.newId());
        List<Lang> languages = gui ? List.of(Lang.JAVA) : Arrays.asList(Lang.values());
        a.apply(J.of(Json.map("classroomId", classroom.id, "title", title, "description", description, "dueAt", due, "allowLate", true,
                "published", true, "gui", gui, "timeLimitMillis", 4000,
                "languages", languages.stream().map(Enum::name).toList(),
                "tests", tests.stream().map(Assignment::testMap).toList())));
        a.createdAt = created;
        store.putAssignment(a);
        return a;
    }
}
