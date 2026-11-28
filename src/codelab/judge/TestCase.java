package codelab.judge;

/** One input and the output a correct program should print. Hidden cases are never shown to students. */
public record TestCase(String input, String expected, boolean hidden) {}
