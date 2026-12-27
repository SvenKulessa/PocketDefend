package com.example.ui.components;

/** Shared deterministic test cases: run with the JVM main or the Android JUnit wrapper. */
public final class PlanetGridLayoutContract {
  private PlanetGridLayoutContract() {}

  private static void expect(float width, float scale, int columns, boolean stackFooter) {
    int actualColumns = PlanetGridLayout.columns(width, scale);
    boolean actualStack = PlanetGridLayout.stackFooter(width, scale);
    if (actualColumns != columns || actualStack != stackFooter) {
      throw new AssertionError("width=" + width + " scale=" + scale +
          " expected=" + columns + "/" + stackFooter +
          " actual=" + actualColumns + "/" + actualStack);
    }
  }

  public static int verify() {
    int cases = 0;
    for (float width : new float[]{320f, 360f, 393f, 412f, 540f}) {
      expect(width, 1f, 3, false);
      cases++;
    }
    expect(299f, 1f, 2, true); cases++;
    expect(300f, 1f, 3, false); cases++;
    expect(320f, .8f, 3, false); cases++;
    expect(320f, 1.3f, 2, true); cases++;
    expect(360f, 1.5f, 2, true); cases++;
    expect(393f, 1.5f, 2, true); cases++;
    expect(412f, 1.5f, 2, true); cases++;
    expect(320f, 2f, 1, true); cases++;
    expect(360f, 2f, 2, true); cases++;
    expect(393f, 2f, 2, true); cases++;
    expect(412f, 2f, 2, true); cases++;
    expect(600f, 2f, 2, false); cases++;
    expect(840f, 2f, 2, false); cases++;
    expect(600f, 1f, 3, false); cases++;
    expect(0f, 1f, 1, true); cases++;
    expect(Float.NaN, 1f, 1, true); cases++;
    expect(Float.POSITIVE_INFINITY, 1f, 1, true); cases++;
    expect(360f, Float.NaN, 1, true); cases++;
    expect(360f, 0f, 1, true); cases++;
    return cases;
  }

  public static void main(String[] args) {
    System.out.println("PLANET_GRID_LAYOUT_CASES=" + verify() + " PASS");
  }
}
