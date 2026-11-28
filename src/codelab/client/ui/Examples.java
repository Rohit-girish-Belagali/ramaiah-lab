package codelab.client.ui;

import codelab.common.Lang;
import java.util.LinkedHashMap;
import java.util.Map;

/** Small interactive programs for the playground. */
final class Examples {
    private Examples() {}

    static Map<String, String> of(Lang lang) {
        Map<String, String> out = new LinkedHashMap<>();
        switch (lang) {
            case JAVA -> {
                out.put("Ask for a name and age", """
                        import java.util.Scanner;

                        public class Main {
                            public static void main(String[] args) {
                                Scanner in = new Scanner(System.in);
                                System.out.print("What is your name? ");
                                String name = in.nextLine();
                                System.out.print("How old are you? ");
                                int age = in.nextInt();
                                System.out.println("Hello " + name + ", next year you will be " + (age + 1) + ".");
                            }
                        }
                        """);
                out.put("Running total until 0", """
                        import java.util.Scanner;

                        public class Main {
                            public static void main(String[] args) {
                                Scanner in = new Scanner(System.in);
                                int total = 0;
                                while (true) {
                                    System.out.print("Number (0 to stop): ");
                                    int value = in.nextInt();
                                    if (value == 0) break;
                                    total += value;
                                    System.out.println("Total so far: " + total);
                                }
                                System.out.println("Final total: " + total);
                            }
                        }
                        """);
            }
            case PYTHON -> {
                out.put("Ask for a name and age", """
                        name = input("What is your name? ")
                        age = int(input("How old are you? "))
                        print(f"Hello {name}, next year you will be {age + 1}.")
                        """);
                out.put("Running total until 0", """
                        total = 0
                        while True:
                            value = int(input("Number (0 to stop): "))
                            if value == 0:
                                break
                            total += value
                            print("Total so far:", total)
                        print("Final total:", total)
                        """);
            }
            case C -> out.put("Ask for a name and age", """
                    #include <stdio.h>

                    int main(void) {
                        char name[50];
                        int age;
                        printf("What is your name? ");
                        scanf("%49s", name);
                        printf("How old are you? ");
                        scanf("%d", &age);
                        printf("Hello %s, next year you will be %d.\\n", name, age + 1);
                        return 0;
                    }
                    """);
            case CPP -> out.put("Ask for a name and age", """
                    #include <iostream>
                    #include <string>
                    using namespace std;

                    int main() {
                        string name;
                        int age;
                        cout << "What is your name? ";
                        getline(cin, name);
                        cout << "How old are you? ";
                        cin >> age;
                        cout << "Hello " << name << ", next year you will be " << age + 1 << "." << endl;
                    }
                    """);
            case JAVASCRIPT -> out.put("Ask for a name and age", """
                    const readline = require('readline');
                    const rl = readline.createInterface({ input: process.stdin, output: process.stdout });

                    rl.question('What is your name? ', (name) => {
                        rl.question('How old are you? ', (age) => {
                            console.log(`Hello ${name}, next year you will be ${Number(age) + 1}.`);
                            rl.close();
                        });
                    });
                    """);
        }
        return out;
    }
}
