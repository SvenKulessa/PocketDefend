package com.example.devicecare;

/** Pure local fixtures only. No Android device, provider or root status is queried. */
public final class BuildMetadataIndicatorsContract {
  private BuildMetadataIndicatorsContract() {}
  private static void expect(String type, String tags, BuildMetadataIndicators.Signal expected) {
    if (BuildMetadataIndicators.classify(type, tags) != expected) {
      throw new AssertionError("Unexpected build metadata classification");
    }
  }
  private static void require(boolean value) {
    if (!value) throw new AssertionError("Unexpected presentation");
  }
  public static int verify() {
    int cases = 0;
    BuildMetadataIndicators.Signal yes = BuildMetadataIndicators.Signal.INDICATORS_OBSERVED;
    BuildMetadataIndicators.Signal no = BuildMetadataIndicators.Signal.NO_LISTED_INDICATORS;
    BuildMetadataIndicators.Signal unknown = BuildMetadataIndicators.Signal.NOT_PROVEN;
    expect("user", "release-keys", no); cases++;
    expect("eng", "release-keys", yes); cases++;
    expect("userdebug", null, yes); cases++;
    expect("user", "test-keys", yes); cases++;
    expect("user", "release-keys,dev-keys", yes); cases++;
    expect("user", "unsigned", yes); cases++;
    expect(null, "release-keys,debug", yes); cases++;
    expect(null, null, unknown); cases++;
    expect("unknown", "release-keys", unknown); cases++;
    expect("user", "unknown", unknown); cases++;
    expect("user", "", unknown); cases++;
    expect("user", "not-test-keys", unknown); cases++;
    expect("user", "release-keys,other", unknown); cases++;
    expect("user", "release-keys,", unknown); cases++;
    expect("user", "test-keys\n", unknown); cases++;
    expect("user", "a".repeat(129), unknown); cases++;
    expect("user", "TEST-KEYS", unknown); cases++;
    require(BuildMetadataIndicators.present(true, yes).contains("Hinweise beobachtet")); cases++;
    require(BuildMetadataIndicators.present(true, no).contains("Root nicht ausgeschlossen")); cases++;
    require(BuildMetadataIndicators.present(true, unknown).contains("nicht belegt")); cases++;
    require(BuildMetadataIndicators.present(false, yes).equals(BuildMetadataIndicators.present(true, unknown))); cases++;
    require(BuildMetadataIndicators.present(false, no).equals(BuildMetadataIndicators.present(true, unknown))); cases++;
    require(BuildMetadataIndicators.present(true, null).equals(BuildMetadataIndicators.present(true, unknown))); cases++;
    BuildMetadataIndicators.PathSignal visible = BuildMetadataIndicators.PathSignal.ENTRY_OBSERVED;
    BuildMetadataIndicators.PathSignal missing = BuildMetadataIndicators.PathSignal.NOT_FOUND_REPORTED;
    BuildMetadataIndicators.PathSignal unavailable = BuildMetadataIndicators.PathSignal.NOT_PROVEN;
    require(BuildMetadataIndicators.combine(yes, unavailable, unavailable) == yes); cases++;
    require(BuildMetadataIndicators.combine(no, visible, missing) == yes); cases++;
    require(BuildMetadataIndicators.combine(unknown, unavailable, visible) == yes); cases++;
    require(BuildMetadataIndicators.combine(no, missing, missing) == no); cases++;
    require(BuildMetadataIndicators.combine(no, missing, unavailable) == unknown); cases++;
    require(BuildMetadataIndicators.combine(unknown, missing, missing) == unknown); cases++;
    require(BuildMetadataIndicators.combine(no, null, missing) == unknown); cases++;
    require(BuildMetadataIndicators.combine(null, null, null) == unknown); cases++;
    require(BuildMetadataIndicators.presentCombined(true, no, visible, unavailable)
        .contains("1 Einträge sichtbar, 0 nicht gefunden gemeldet, 1 unbekannt")); cases++;
    require(BuildMetadataIndicators.presentCombined(true, no, missing, missing)
        .contains("Root nicht ausgeschlossen")); cases++;
    require(BuildMetadataIndicators.presentCombined(true, no, missing, unavailable)
        .contains("Hinweise unvollständig")); cases++;
    require(BuildMetadataIndicators.presentCombined(false, yes, visible, visible)
        .equals("Root-Status: unbekannt (kein bestätigter lokaler Readback).")); cases++;
    require(BuildMetadataIndicators.presentCombined(true, null, null, null)
        .contains("0 Einträge sichtbar, 0 nicht gefunden gemeldet, 2 unbekannt")); cases++;
    return cases;
  }
  public static void main(String[] args) {
    System.out.println("BUILD_METADATA_INDICATORS_CASES=" + verify() + " PASS");
  }
}
