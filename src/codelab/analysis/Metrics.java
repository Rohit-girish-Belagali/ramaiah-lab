package codelab.analysis;

/** Measurements taken from source code. All of them are plain counting, with no AI involved. */
public record Metrics(int codeLines, int longestFunction, int deepestNesting, int mostBranches,
                      int repeatedLines, int longLines, int emptyCatches) {}
