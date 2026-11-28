package codelab.common;

import java.util.Arrays;
import java.util.Optional;

/** Languages CodeLab understands. Each has a starter program shown in an empty editor. */
public enum Lang {
    JAVA("Java", """
            import java.util.*;

            public class Main {
                public static void main(String[] args) {
                    Scanner in = new Scanner(System.in);
                    // Write your solution here
                }
            }
            """),
    PYTHON("Python", """
            def main():
                # Write your solution here
                pass


            main()
            """),
    C("C", """
            #include <stdio.h>

            int main(void) {
                /* Write your solution here */
                return 0;
            }
            """),
    CPP("C++", """
            #include <iostream>
            using namespace std;

            int main() {
                // Write your solution here
                return 0;
            }
            """),
    JAVASCRIPT("JavaScript", """
            const input = require('fs').readFileSync(0, 'utf8');
            // Write your solution here
            """);

    public final String label;
    public final String starter;

    Lang(String label, String starter) {
        this.label = label;
        this.starter = starter;
    }

    public static Optional<Lang> parse(String id) {
        return Arrays.stream(values()).filter(l -> l.name().equals(id)).findFirst();
    }
}
