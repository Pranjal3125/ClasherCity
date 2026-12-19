package network.clasher.clashercity.map;

import network.clasher.clashercity.model.Area;
import network.clasher.clashercity.model.Plot;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class CityMapRendererTest {

    private static boolean containsColor(BufferedImage img, int x1, int y1, int x2, int y2, Color target) {
        int rgb = target.getRGB();
        for (int y = y1; y <= y2; y++) {
            for (int x = x1; x <= x2; x++) {
                if (img.getRGB(x, y) == rgb) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    void rendersExact128x128CanvasWithHeaderAndFourSwatchLegend() {
        UUID owner = UUID.randomUUID();
        List<Plot> plots = List.of(
                new Plot("A-01", "clasher_city", 0, 0, 15, 15, 1000.0, null, null),
                new Plot("A-02", "clasher_city", 20, 0, 35, 15, 1500.0, owner.toString(), "Alice")
        );
        List<Area> areas = List.of(
                new Area("ROAD-1", "clasher_city", "ROAD", 16, 0, 19, 15),
                new Area("PLAZA", "clasher_city", "PUBLIC", 0, 16, 35, 25)
        );

        BufferedImage img = CityMapRenderer.renderMapImage(plots, areas);
        assertEquals(128, img.getWidth());
        assertEquals(128, img.getHeight());

        // Header bar y=0..12 must have header title text
        assertTrue(containsColor(img, 0, 0, 127, 12, CityMapRenderer.COLOR_HEADER_TEXT),
                "Header title missing from header band");

        // Viewport y=15..115 must contain all 4 city feature colors
        assertTrue(containsColor(img, 5, 15, 122, 115, CityMapRenderer.COLOR_FREE));
        assertTrue(containsColor(img, 5, 15, 122, 115, CityMapRenderer.COLOR_SOLD));
        assertTrue(containsColor(img, 5, 15, 122, 115, CityMapRenderer.COLOR_ROAD));
        assertTrue(containsColor(img, 5, 15, 122, 115, CityMapRenderer.COLOR_PUBLIC));

        // Legend footer y=117..127 must contain all 4 color swatches inside x=4..124
        assertTrue(containsColor(img, 4, 117, 124, 127, CityMapRenderer.COLOR_FREE), "Legend missing Free swatch");
        assertTrue(containsColor(img, 4, 117, 124, 127, CityMapRenderer.COLOR_SOLD), "Legend missing Sold swatch");
        assertTrue(containsColor(img, 4, 117, 124, 127, CityMapRenderer.COLOR_ROAD), "Legend missing Road swatch");
        assertTrue(containsColor(img, 4, 117, 124, 127, CityMapRenderer.COLOR_PUBLIC), "Legend missing Public swatch");
    }

    @Test
    void emptyCityRendersEmptyStateLabelInsideViewport() {
        BufferedImage img = CityMapRenderer.renderMapImage(List.of(), List.of());
        assertEquals(128, img.getWidth());
        assertEquals(128, img.getHeight());

        int bgRgb = CityMapRenderer.COLOR_BG.getRGB();
        int nonBgCount = 0;
        for (int y = CityMapRenderer.VIEWPORT_Y; y < CityMapRenderer.VIEWPORT_Y + CityMapRenderer.VIEWPORT_H; y++) {
            for (int x = CityMapRenderer.VIEWPORT_X; x < CityMapRenderer.VIEWPORT_X + CityMapRenderer.VIEWPORT_W; x++) {
                if (img.getRGB(x, y) != bgRgb) {
                    nonBgCount++;
                }
            }
        }
        assertTrue(nonBgCount > 20, "Empty city viewport should render an informative empty-state label");
    }

    @Test
    void nonSquareCityIsCenteredInsideViewportWithoutOverflow() {
        // Wide 200x20 plot strip -> should be vertically centered inside y=15..115
        Plot wide = new Plot("WIDE", "clasher_city", 0, 0, 199, 19, 1000.0, null, null);
        BufferedImage wideImg = CityMapRenderer.renderMapImage(List.of(wide), List.of());

        int freeRgb = CityMapRenderer.COLOR_FREE.getRGB();
        int borderRgb = CityMapRenderer.COLOR_PLOT_BORDER.getRGB();
        int minPlotY = Integer.MAX_VALUE;
        int maxPlotY = Integer.MIN_VALUE;
        for (int y = CityMapRenderer.VIEWPORT_Y; y < CityMapRenderer.VIEWPORT_Y + CityMapRenderer.VIEWPORT_H; y++) {
            for (int x = CityMapRenderer.VIEWPORT_X; x < CityMapRenderer.VIEWPORT_X + CityMapRenderer.VIEWPORT_W; x++) {
                int rgb = wideImg.getRGB(x, y);
                if (rgb == freeRgb || rgb == borderRgb) {
                    minPlotY = Math.min(minPlotY, y);
                    maxPlotY = Math.max(maxPlotY, y);
                }
            }
        }
        assertTrue(minPlotY > CityMapRenderer.VIEWPORT_Y + 20, "Wide city not vertically centered: minY=" + minPlotY);
        int topMargin = minPlotY - CityMapRenderer.VIEWPORT_Y;
        int bottomMargin = (CityMapRenderer.VIEWPORT_Y + CityMapRenderer.VIEWPORT_H - 1) - maxPlotY;
        assertTrue(Math.abs(topMargin - bottomMargin) <= 2,
                "Wide city asymmetric vertical centering: top=" + topMargin + " bottom=" + bottomMargin);

        // Tall 20x200 plot strip -> should be horizontally centered inside x=5..122
        Plot tall = new Plot("TALL", "clasher_city", 0, 0, 19, 199, 1000.0, null, null);
        BufferedImage tallImg = CityMapRenderer.renderMapImage(List.of(tall), List.of());
        int minPlotX = Integer.MAX_VALUE;
        int maxPlotX = Integer.MIN_VALUE;
        for (int y = CityMapRenderer.VIEWPORT_Y; y < CityMapRenderer.VIEWPORT_Y + CityMapRenderer.VIEWPORT_H; y++) {
            for (int x = CityMapRenderer.VIEWPORT_X; x < CityMapRenderer.VIEWPORT_X + CityMapRenderer.VIEWPORT_W; x++) {
                int rgb = tallImg.getRGB(x, y);
                if (rgb == freeRgb || rgb == borderRgb) {
                    minPlotX = Math.min(minPlotX, x);
                    maxPlotX = Math.max(maxPlotX, x);
                }
            }
        }
        assertTrue(minPlotX > CityMapRenderer.VIEWPORT_X + 20, "Tall city not horizontally centered: minX=" + minPlotX);
        int leftMargin = minPlotX - CityMapRenderer.VIEWPORT_X;
        int rightMargin = (CityMapRenderer.VIEWPORT_X + CityMapRenderer.VIEWPORT_W - 1) - maxPlotX;
        assertTrue(Math.abs(leftMargin - rightMargin) <= 2,
                "Tall city asymmetric horizontal centering: left=" + leftMargin + " right=" + rightMargin);
    }

    @Test
    void plotBordersNeverOvershootAndTinyPlotsSkipBorder() {
        // Two flush-adjacent square plots: if drawRect overshoots by +1px, border overwrites adjacent plot's left edge
        Plot left = new Plot("L", "clasher_city", 0, 0, 49, 49, 100.0, null, null);
        Plot right = new Plot("R", "clasher_city", 50, 0, 99, 49, 100.0, UUID.randomUUID().toString(), "Bob");
        BufferedImage img = CityMapRenderer.renderMapImage(List.of(left, right), List.of());

        // Find rightmost x of left plot (GREEN) and leftmost x of right plot (RED) along interior row y=60
        int freeRgb = CityMapRenderer.COLOR_FREE.getRGB();
        int soldRgb = CityMapRenderer.COLOR_SOLD.getRGB();
        int borderRgb = CityMapRenderer.COLOR_PLOT_BORDER.getRGB();

        int leftFillMaxX = -1;
        int rightFillMinX = Integer.MAX_VALUE;
        for (int x = CityMapRenderer.VIEWPORT_X; x < CityMapRenderer.VIEWPORT_X + CityMapRenderer.VIEWPORT_W; x++) {
            int rgb = img.getRGB(x, 60);
            if (rgb == freeRgb) leftFillMaxX = Math.max(leftFillMaxX, x);
            if (rgb == soldRgb) rightFillMinX = Math.min(rightFillMinX, x);
        }
        assertTrue(leftFillMaxX > 0 && rightFillMinX < 128);
        // Right plot's border is at rightFillMinX - 1; left plot's border is at leftFillMaxX + 1.
        // With cw-1 drawRect, left plot's right border does NOT spill onto rightFillMinX!
        assertEquals(soldRgb, img.getRGB(rightFillMinX, 60));
        assertNotEquals(borderRgb, img.getRGB(rightFillMinX, 60));

        // Tiny plot inside huge 1000x1000 world (cw=1 or 2 -> skips drawRect so fill color remains visible)
        Plot tiny = new Plot("TINY", "clasher_city", 0, 0, 2, 2, 100.0, null, null);
        Plot far = new Plot("FAR", "clasher_city", 990, 990, 999, 999, 100.0, null, null);
        BufferedImage tinyImg = CityMapRenderer.renderMapImage(List.of(tiny, far), List.of());
        assertTrue(containsColor(tinyImg, 5, 15, 122, 115, CityMapRenderer.COLOR_FREE),
                "Tiny plot fill color was occluded by border");
    }

    @Test
    void longPlotIdsClipOrTruncateInsidePlotBoundsWithoutBleeding() {
        // Two adjacent 32x32 plots; A has a 32-char ID that would easily bleed into B without FontMetrics/clipping
        Plot a = new Plot("ExtremelyLongPlotIdentifier12345", "clasher_city", 0, 0, 31, 31, 100.0, null, null);
        Plot b = new Plot("B", "clasher_city", 32, 0, 63, 31, 100.0, UUID.randomUUID().toString(), "Bob");
        BufferedImage img = CityMapRenderer.renderMapImage(List.of(a, b), List.of());

        // Check top/bottom background margins outside the two plots contain ZERO white text pixels
        int whiteRgb = Color.WHITE.getRGB();
        assertFalse(containsColor(img, 5, 15, 122, 35, Color.WHITE), "Label bled above plot bounds");
        assertFalse(containsColor(img, 5, 95, 122, 115, Color.WHITE), "Label bled below plot bounds");

        // Also directly verify fitPlotLabel truncation & skip thresholds
        BufferedImage probe = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = probe.createGraphics();
        try {
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 7));
            FontMetrics fm = g.getFontMetrics();

            assertEquals("A1", CityMapRenderer.fitPlotLabel("A1", 40, 20, fm));
            String truncated = CityMapRenderer.fitPlotLabel("ExtremelyLongPlotIdentifier12345", 24, 16, fm);
            assertNotNull(truncated);
            assertTrue(truncated.endsWith(".."), "Expected '..' truncation, got: " + truncated);
            assertTrue(fm.stringWidth(truncated) <= 22, "Truncated label exceeded box inner width");

            assertNull(CityMapRenderer.fitPlotLabel("A-01", 10, 12, fm), "Plot too narrow (cw < 14) should skip label");
            assertNull(CityMapRenderer.fitPlotLabel("A-01", 30, 6, fm), "Plot too short (ch < 10) should skip label");
            assertNotEquals(whiteRgb, probe.getRGB(0, 0));
        } finally {
            g.dispose();
        }
    }

    @Test
    void rendersFarRightAndFarBottomPlotsAndAreasInLargeCities() {
        List<Plot> plots = List.of(
                new Plot("ORIGIN", "clasher_city", 0, 0, 9, 9, 100.0, null, null),
                new Plot("FAR_EAST", "clasher_city", 9990, 0, 9999, 9, 100.0, UUID.randomUUID().toString(), "Alice")
        );
        List<Area> areas = List.of(
                new Area("SOUTH_RD", "clasher_city", "ROAD", 0, 9990, 9, 9999)
        );
        BufferedImage img = CityMapRenderer.renderMapImage(plots, areas);
        assertTrue(containsColor(img, 5, 15, 122, 115, CityMapRenderer.COLOR_FREE));
        assertTrue(containsColor(img, 5, 15, 122, 115, CityMapRenderer.COLOR_SOLD));
        assertTrue(containsColor(img, 5, 15, 122, 115, CityMapRenderer.COLOR_ROAD));
    }
}
