# Ramaiah Lab — a classroom coding lab

> **Rohit Girish Belagali** · 25ETIS411089 · Programming Paradigm (CSD207B) assignment
>
> Project page: https://ramaiah-lab.vercel.app
>
> A student project. Not an official university service. The code and files keep the working name `codelab`.

![Sign-in screen](screenshots/01-login.png)

![Teacher dashboard](screenshots/08-teacher-dashboard.png)

Java 17 · Swing desktop app · Java server. One teacher, many classrooms. **No AI features.**

## Try it
Tested on macOS only.

```bash
./run-demo.sh
```
This opens a sample class with fictional students. Use the **Teacher** or **Student** button on the sign-in screen.
Demo mode runs only on your computer and never sends real email. The first build needs a JDK 17 or newer.
On a Mac, compiling and running student code uses the macOS sandbox. C and C++ need Xcode, and JavaScript needs Node.

## Features
**Students**
- Java, Python, C, C++ and JavaScript, with a playground and example programs
- **Live terminal:** prompts appear immediately, you type while the program runs, and typed text has its own colour
- **Readable errors:** the line is highlighted and common errors are explained in plain English
- **Output comparison:** expected and actual output side by side, with the reason they differ
- Autosaved drafts, saved programs, open and download files, find and replace, light or dark editor, text size

**Teacher**
- Classrooms, with assignments and students kept separate
- Import a class from Excel (`.xlsx`) or CSV, with a preview and a template
- Temporary passwords, downloadable as Excel and optionally emailed, with sent or failed status
- Seat map with one screen per student, and live progress: who has and hasn't submitted, filters, search, mark export
- Hidden tests, deadlines, late work, manual marks and comments, copying assignments between classrooms
- Best solutions, and side-by-side review of similar code

## How marking works
| Part | Marks | Rule |
|---|---|---|
| Correctness | 70 | In proportion to tests passed |
| Code quality | 20 | Long functions, deep nesting, many branches, repeated lines, long lines, ignored errors |
| Speed | 10 | Only if every test passes; compared within the same language; small differences ignored |

Quality and speed count only after at least one test passes. The teacher can override any score.
Swing GUI assignments are **compile-checked only**: the teacher reviews the code and gives marks.
Ramaiah Lab does not open the student's window. In **Best solutions**, ties go to the earlier submission.

The similar-code check ignores names, numbers, text and comments, and skips very short programs.
**A match is a reason to look, not proof of copying.**

## How it is built
```
Swing app  ──HTTPS + JSON──▶  Server ── job queue ──▶ Judge ──▶ Sandbox (macOS or Docker)
                               │  └── live runs (interactive terminal)
                               ├── Store (one JSON file, saved atomically)
                               └── Mail queue ──▶ SMTP
```

| Folder in `src/codelab` | Purpose |
|---|---|
| `client`, `client/ui` | Network client, Excel reader, Swing screens |
| `server` | Requests, permissions, storage, accounts, queues |
| `judge` | Sandboxes, language runners, tests, live runs |
| `analysis` | Quality, similarity, scoring, error help, output comparison |
| `mail` | Safe email building and SMTP sending |

## Programming paradigms shown (for the report)
| Paradigm | Where to point in the demo |
|---|---|
| **Object-oriented** | `LanguageRunner` and its subclasses (inheritance, polymorphism); `Sandbox` interface with `MacSandbox` and `DockerSandbox`; `Mailer` implementations; encapsulation in `Store` |
| **Functional** | `QualityAnalyzer.RULES` (a list of functions); streams in `Api.board` and `DashboardPanel.fillBest`; `DataTable` columns defined by functions; records |
| **Event-driven** | Swing listeners and timers: `WorkspacePanel`, `DashboardPanel`, `TerminalPanel` |
| **Concurrent** | `JobQueue` worker pool, `LiveRuns`, background network calls in `Session`, synchronized `Store` |

For the required comparison, **object-oriented versus functional** has the clearest examples here.
Adding a language is mostly a new `LanguageRunner`, but also needs a `Lang` entry, sandbox tools,
editor colouring and error patterns.

## Safety
- Student code runs without network access and cannot read server files. It cannot write files while running.
- Time, memory and output are limited. Docker also limits processes; the Mac sandbox blocks new processes.
- The server attacks its own sandbox at startup and refuses to start if an attack works.
- Passwords are stored as salted PBKDF2 hashes. Repeated wrong passwords are blocked for five minutes.
- Students never receive hidden tests, and their program's output on hidden tests is withheld.
- The server refuses network use without HTTPS unless you explicitly override it.

No sandbox is perfect. Keep the server for Ramaiah Lab only, and keep Docker and the system updated.

## Tests
```bash
./test.sh
```
```bash
./test.sh docker
```
The Docker run needs `docker build -t codelab-runner:1 deploy/runner` first.
`./snapshots.sh FOLDER` saves pictures of the main screens for a visual check.

## Limits
- One source file per program.
- Live terminals are limited to the larger of 12 or four per judge worker. When all are busy, others must wait.
  **A full lab of 60 pressing Run together would exceed this.** Submitting and checking samples use a waiting line instead.
- A live run ends after 3 minutes, after 90 quiet seconds, or after 15 seconds of processor time.
- Load was tested on one Mac with 59 Java submissions at once, not on AWS. A small cloud server will be slower.
- Data is one JSON file: suitable for a few classrooms, not a whole university.
- Students cannot reset forgotten passwords; the teacher does.
- Apple has deprecated the macOS sandbox tool used for local runs. Use Docker for a real class.

## Libraries and sources
- Licence notices: [THIRD_PARTY.md](THIRD_PARTY.md)
- [FlatLaf 3.5.4](https://github.com/JFormDesigner/FlatLaf), Apache License 2.0 (modern Swing theme)
- [RSyntaxTextArea 3.5.4](https://github.com/bobbylight/RSyntaxTextArea), BSD license (code editor)
- Similarity method: Schleimer, Wilkerson and Aiken, "Winnowing: Local Algorithms for Document Fingerprinting", SIGMOD 2003
- AWS setup: see [DEPLOY.md](DEPLOY.md)
