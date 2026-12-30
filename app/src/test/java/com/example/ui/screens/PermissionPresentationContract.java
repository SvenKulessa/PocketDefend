package com.example.ui.screens;

/** Exact deterministic presentation checks, no Android data or security decision changes. */
public final class PermissionPresentationContract {
  private PermissionPresentationContract() {}

  private static void expect(boolean condition, String label) {
    if (!condition) throw new AssertionError(label);
  }

  public static int verify() {
    int cases = 0;
    for (boolean high : new boolean[]{false, true}) {
      for (boolean sensitive : new boolean[]{false, true}) {
        for (boolean system : new boolean[]{false, true}) {
          expect(PermissionPresentation.isReviewWarning(high) == high, "existing review preserved"); cases++;
          expect(PermissionPresentation.isSensitive(sensitive) == sensitive, "sensitivity preserved"); cases++;
          String label = PermissionPresentation.managementContext(system);
          expect(label.contains("Rollenbezug und OS-Fixierung nicht ermittelt"), "unknown management evidence"); cases++;
          expect(label.startsWith("System-App") == system, "system context only"); cases++;
        }
      }
    }
    for (boolean high : new boolean[]{false, true}) {
      for (boolean system : new boolean[]{false, true}) {
        for (boolean independent : new boolean[]{false, true}) {
          boolean expected = high && (!system || independent);
          expect(PermissionPresentation.isRedReview(high, system, independent) == expected,
              "only heuristic system high can be amber"); cases++;
          expect(PermissionPresentation.isReviewWarning(high) == high, "raw HIGH never downgraded"); cases++;
          expect(PermissionPresentation.reviewContext(high, system).contains("ungeklärt") == (high && system),
              "system high retains uncertainty"); cases++;
        }
      }
    }
    return cases;
  }

  public static void main(String[] args) {
    System.out.println("PERMISSION_PRESENTATION_CASES=" + verify() + " PASS");
  }
}
