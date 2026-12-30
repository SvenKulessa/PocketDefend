package com.example.devicecare;

/** Passive build metadata only; this never establishes device root status or attestation. */
public final class BuildMetadataIndicators {
  public enum Signal { INDICATORS_OBSERVED, NO_LISTED_INDICATORS, NOT_PROVEN }
  public enum PathSignal { ENTRY_OBSERVED, NOT_FOUND_REPORTED, NOT_PROVEN }

  private BuildMetadataIndicators() {}

  public static Signal classify(String type, String tags) {
    // Match public metadata values, not substrings or package/filesystem probes.
    boolean developmentType = "eng".equals(type) || "userdebug".equals(type);
    boolean validTags = tags != null && tags.length() <= 128 &&
        tags.matches("[a-z0-9-]{1,32}(,[a-z0-9-]{1,32})*");
    if (developmentType) return Signal.INDICATORS_OBSERVED;
    if (validTags) {
      for (String tag : tags.split(",")) {
        if ("test-keys".equals(tag) || "dev-keys".equals(tag) ||
            "debug".equals(tag) || "unsigned".equals(tag)) {
          return Signal.INDICATORS_OBSERVED;
        }
      }
    }
    // Only the known standard pair supports the limited negative observation.
    if ("user".equals(type) && "release-keys".equals(tags)) {
      return Signal.NO_LISTED_INDICATORS;
    }
    return Signal.NOT_PROVEN;
  }

  /** A reported absence is not evidence that no superuser facility exists. */
  public static Signal combine(Signal build, PathSignal first, PathSignal second) {
    if (build == Signal.INDICATORS_OBSERVED || first == PathSignal.ENTRY_OBSERVED ||
        second == PathSignal.ENTRY_OBSERVED) return Signal.INDICATORS_OBSERVED;
    if (build == Signal.NO_LISTED_INDICATORS && first == PathSignal.NOT_FOUND_REPORTED &&
        second == PathSignal.NOT_FOUND_REPORTED) return Signal.NO_LISTED_INDICATORS;
    return Signal.NOT_PROVEN;
  }

  public static String presentCombined(boolean localReadback, Signal build, PathSignal first, PathSignal second) {
    if (!localReadback) return "Root-Status: unbekannt (kein bestätigter lokaler Readback).";
    Signal signal = combine(build, first, second);
    String summary = signal == Signal.INDICATORS_OBSERVED ? "Hinweise beobachtet; kein Root-Nachweis"
        : signal == Signal.NO_LISTED_INDICATORS ? "keine der geprüften Hinweise; Root nicht ausgeschlossen"
        : "Hinweise unvollständig; Root nicht belegt";
    int observed = count(first, second, PathSignal.ENTRY_OBSERVED);
    int missing = count(first, second, PathSignal.NOT_FOUND_REPORTED);
    return "Root-Status: unbekannt (" + summary + "). Build-Metadaten: " +
        (build == null ? Signal.NOT_PROVEN : build) + "; SU-Pfade (2): " +
        observed + " Einträge sichtbar, " + missing + " nicht gefunden gemeldet, " +
        (2 - observed - missing) + " unbekannt; nur App-Sicht, kein Attest.";
  }

  private static int count(PathSignal first, PathSignal second, PathSignal expected) {
    return (first == expected ? 1 : 0) + (second == expected ? 1 : 0);
  }

  public static String present(boolean localReadback, Signal signal) {
    if (!localReadback || signal == null || signal == Signal.NOT_PROVEN) {
      return "Root-Status: unbekannt (Build-Hinweise nicht belegt; kein Root-Nachweis).";
    }
    if (signal == Signal.INDICATORS_OBSERVED) {
      return "Root-Status: unbekannt (Entwicklungs-/Test-Build-Hinweise beobachtet; kein Root-Nachweis).";
    }
    return "Root-Status: unbekannt (keine der geprüften Build-Hinweise; Root nicht ausgeschlossen).";
  }
}
