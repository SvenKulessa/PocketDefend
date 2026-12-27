package com.example.ui.screens;

/** Presentation only: never changes permission findings, filters, scores or security actions. */
final class PermissionPresentation {
  private PermissionPresentation() {}

  static boolean isReviewWarning(boolean existingHighConcern) {
    return existingHighConcern;
  }

  // A HIGH count/combination remains HIGH. Only the heuristic presentation is calmer
  // for OS-observed system origin, never if separate posture warnings exist.
  static boolean isRedReview(boolean existingHighConcern, boolean systemApp,
      boolean independentWarning) {
    return existingHighConcern && (!systemApp || independentWarning);
  }

  static String reviewContext(boolean existingHighConcern, boolean systemApp) {
    return existingHighConcern && systemApp
        ? " · System-Kontext, Rolle/OS-Fixierung ungeklärt" : "";
  }

  static boolean isSensitive(boolean existingSensitiveCategory) {
    return existingSensitiveCategory;
  }

  static String managementContext(boolean systemApp) {
    return (systemApp ? "System-App (Android-Metadaten). " : "") +
        "Rollenbezug und OS-Fixierung nicht ermittelt; weder aus dem Namen noch aus der Herkunft ableitbar.";
  }
}
