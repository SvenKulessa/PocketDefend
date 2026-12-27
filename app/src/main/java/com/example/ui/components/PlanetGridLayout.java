package com.example.ui.components;

/** Layout policy only: use a conservative effective width for scalable text.
 *  This does not measure rendered text or device accessibility. */
final class PlanetGridLayout {
  static final float MAX_SURFACE_WIDTH_DP = 540f;
  static final float GRID_PADDING_DP = 8f;

  private PlanetGridLayout() {}

  private static float effectiveWidth(float widthDp, float fontScale) {
    if (Float.isNaN(widthDp) || Float.isInfinite(widthDp) || widthDp <= 0f ||
        Float.isNaN(fontScale) || Float.isInfinite(fontScale) || fontScale <= 0f) {
      return 0f;
    }
    return widthDp / Math.max(1f, fontScale);
  }

  static int columns(float widthDp, float fontScale) {
    // The grid cannot grow with the surrounding viewport beyond its visible surface.
    // Keep established viewport thresholds for smaller widths; the cap is conservative.
    float width = Math.min(effectiveWidth(widthDp, fontScale),
        effectiveWidth(MAX_SURFACE_WIDTH_DP - 2f * GRID_PADDING_DP, fontScale));
    if (width < 180f) return 1;
    return width < 300f ? 2 : 3;
  }

  static boolean stackFooter(float widthDp, float fontScale) {
    return effectiveWidth(widthDp, fontScale) < 300f;
  }
}
