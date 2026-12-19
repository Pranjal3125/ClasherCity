package network.clasher.clashercity.map;

import network.clasher.clashercity.model.Area;
import network.clasher.clashercity.model.Plot;
import network.clasher.clashercity.storage.CityDatabase;
import network.clasher.clashercity.util.FormatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders a 128x128 top-down schematic map of city plots, roads, and public areas onto a Minecraft MapView.
 */
public final class CityMapRenderer extends MapRenderer {
    public static final int MAP_SIZE = 128;
    public static final int HEADER_HEIGHT = 14;       // y = 0..13
    public static final int VIEWPORT_X = 5;           // x = 5..122
    public static final int VIEWPORT_Y = 15;          // y = 15..115
    public static final int VIEWPORT_W = 118;         // 5 + 118 - 1 = 122
    public static final int VIEWPORT_H = 101;         // 15 + 101 - 1 = 115
    public static final int LEGEND_Y = 117;           // y = 117..127

    public static final Color COLOR_BG = new Color(31, 38, 45);
    public static final Color COLOR_BAR = new Color(22, 27, 33);
    public static final Color COLOR_DIVIDER = new Color(54, 65, 77);
    public static final Color COLOR_FREE = new Color(42, 170, 85);
    public static final Color COLOR_SOLD = new Color(185, 63, 63);
    public static final Color COLOR_ROAD = new Color(115, 121, 128);
    public static final Color COLOR_PUBLIC = new Color(70, 125, 185);
    public static final Color COLOR_PLOT_BORDER = new Color(20, 25, 28);
    public static final Color COLOR_HEADER_TEXT = new Color(245, 198, 66);

    private final CityDatabase db;
    private BufferedImage cached;
    private long lastBuild;

    public CityMapRenderer(CityDatabase db) {
        super(false);
        this.db = db;
    }

    public void invalidate() {
        cached = null;
        lastBuild = 0L;
    }

    @Override
    public void render(MapView view, MapCanvas canvas, Player player) {
        if (cached == null || System.currentTimeMillis() - lastBuild > 5_000L) {
            cached = buildMapImage();
            lastBuild = System.currentTimeMillis();
        }
        canvas.drawImage(0, 0, cached);
    }

    public ItemStack createMapItem(World cityWorld) {
        MapView view = Bukkit.createMap(cityWorld);
        for (MapRenderer renderer : new ArrayList<>(view.getRenderers())) {
            view.removeRenderer(renderer);
        }
        view.setScale(MapView.Scale.CLOSEST);
        view.setTrackingPosition(false);
        view.addRenderer(this);

        ItemStack map = new ItemStack(Material.FILLED_MAP);
        if (map.getItemMeta() instanceof MapMeta meta) {
            meta.setMapView(view);
            meta.displayName(FormatUtil.noItalic(FormatUtil.mm("<aqua><bold>ClasherCity Map</bold></aqua>")));
            meta.lore(List.of(
                    FormatUtil.noItalic(FormatUtil.mm("<green>● Green:</green> <gray>Available plots</gray>")),
                    FormatUtil.noItalic(FormatUtil.mm("<red>● Red:</red> <gray>Purchased plots</gray>")),
                    FormatUtil.noItalic(FormatUtil.mm("<gray>● Grey: Roads</gray>")),
                    FormatUtil.noItalic(FormatUtil.mm("<blue>● Blue:</blue> <gray>Public areas</gray>"))
            ));
            map.setItemMeta(meta);
        }
        return map;
    }

    public BufferedImage buildMapImage() {
        try {
            List<Plot> plots = db.getPlots();
            List<Area> areas = db.getAreas();
            return renderMapImage(plots, areas);
        } catch (Exception ex) {
            return renderErrorImage();
        }
    }

    public static BufferedImage renderMapImage(List<Plot> plots, List<Area> areas) {
        List<Plot> safePlots = plots == null ? List.of() : plots;
        List<Area> safeAreas = areas == null ? List.of() : areas;

        BufferedImage image = new BufferedImage(MAP_SIZE, MAP_SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);

            // Base background
            g.setColor(COLOR_BG);
            g.fillRect(0, 0, MAP_SIZE, MAP_SIZE);

            // Header bar (y = 0..13)
            g.setColor(COLOR_BAR);
            g.fillRect(0, 0, MAP_SIZE, HEADER_HEIGHT - 1);
            g.setColor(COLOR_DIVIDER);
            g.drawLine(0, HEADER_HEIGHT - 1, MAP_SIZE - 1, HEADER_HEIGHT - 1);

            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 8));
            FontMetrics headerFm = g.getFontMetrics();
            String headerTitle = "CLASHER CITY";
            int headerX = Math.max(4, (MAP_SIZE - headerFm.stringWidth(headerTitle)) / 2);
            int headerY = Math.min(HEADER_HEIGHT - 3, (HEADER_HEIGHT - 1 + headerFm.getAscent() - headerFm.getDescent()) / 2);
            g.setColor(COLOR_HEADER_TEXT);
            g.drawString(headerTitle, headerX, headerY);

            // Viewport outer frame (x = 4..123, y = 14..116) strictly outside interior (5..122, 15..115)
            g.setColor(COLOR_DIVIDER);
            g.drawRect(VIEWPORT_X - 1, VIEWPORT_Y - 1, VIEWPORT_W + 1, VIEWPORT_H + 1);

            if (safePlots.isEmpty() && safeAreas.isEmpty()) {
                drawEmptyState(g);
            } else {
                drawCityGeometry(g, safePlots, safeAreas);
            }

            // Legend Footer (y = 117..127)
            drawLegendFooter(g);
        } finally {
            g.dispose();
        }
        return image;
    }

    private static void drawEmptyState(Graphics2D g) {
        Shape prevClip = g.getClip();
        g.setClip(VIEWPORT_X, VIEWPORT_Y, VIEWPORT_W, VIEWPORT_H);
        try {
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 8));
            FontMetrics fm = g.getFontMetrics();
            String msg = "NO PLOTS YET";
            int tx = VIEWPORT_X + (VIEWPORT_W - fm.stringWidth(msg)) / 2;
            int ty = VIEWPORT_Y + (VIEWPORT_H / 2) - 2;
            g.setColor(new Color(205, 214, 224));
            g.drawString(msg, tx, ty);

            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 7));
            FontMetrics subFm = g.getFontMetrics();
            String sub = "Use /clcity createplot";
            int sx = VIEWPORT_X + (VIEWPORT_W - subFm.stringWidth(sub)) / 2;
            int sy = ty + subFm.getHeight() + 2;
            g.setColor(new Color(145, 156, 168));
            g.drawString(sub, sx, sy);
        } finally {
            g.setClip(prevClip);
        }
    }

    private static void drawCityGeometry(Graphics2D g, List<Plot> plots, List<Area> areas) {
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;

        for (Plot p : plots) {
            minX = Math.min(minX, p.minX());
            maxX = Math.max(maxX, p.maxX());
            minZ = Math.min(minZ, p.minZ());
            maxZ = Math.max(maxZ, p.maxZ());
        }
        for (Area a : areas) {
            minX = Math.min(minX, a.minX());
            maxX = Math.max(maxX, a.maxX());
            minZ = Math.min(minZ, a.minZ());
            maxZ = Math.max(maxZ, a.maxZ());
        }

        long worldWidth = Math.max(1L, (long) maxX - minX + 1L);
        long worldDepth = Math.max(1L, (long) maxZ - minZ + 1L);
        double scale = Math.min((double) VIEWPORT_W / worldWidth, (double) VIEWPORT_H / worldDepth);

        double scaledW = worldWidth * scale;
        double scaledH = worldDepth * scale;
        double offsetX = VIEWPORT_X + (VIEWPORT_W - scaledW) / 2.0;
        double offsetY = VIEWPORT_Y + (VIEWPORT_H - scaledH) / 2.0;

        int vpRight = VIEWPORT_X + VIEWPORT_W;
        int vpBottom = VIEWPORT_Y + VIEWPORT_H;

        Shape prevClip = g.getClip();
        g.setClip(VIEWPORT_X, VIEWPORT_Y, VIEWPORT_W, VIEWPORT_H);
        try {
            for (Area a : areas) {
                int x1 = projectStart(offsetX, a.minX(), minX, scale, VIEWPORT_X, vpRight - 1);
                int x2 = clamp((int) Math.round(offsetX + (a.maxX() + 1L - minX) * scale), x1 + 1, vpRight);
                int y1 = projectStart(offsetY, a.minZ(), minZ, scale, VIEWPORT_Y, vpBottom - 1);
                int y2 = clamp((int) Math.round(offsetY + (a.maxZ() + 1L - minZ) * scale), y1 + 1, vpBottom);
                int cw = Math.min(Math.max(1, x2 - x1), vpRight - x1);
                int ch = Math.min(Math.max(1, y2 - y1), vpBottom - y1);
                if (cw <= 0 || ch <= 0) continue;

                g.setColor(a.type().equalsIgnoreCase("ROAD") ? COLOR_ROAD : COLOR_PUBLIC);
                g.fillRect(x1, y1, cw, ch);
            }

            Font labelFont = new Font(Font.SANS_SERIF, Font.BOLD, 7);
            g.setFont(labelFont);
            FontMetrics fm = g.getFontMetrics();
            g.setStroke(new BasicStroke(1));

            for (Plot p : plots) {
                int x1 = projectStart(offsetX, p.minX(), minX, scale, VIEWPORT_X, vpRight - 1);
                int x2 = clamp((int) Math.round(offsetX + (p.maxX() + 1L - minX) * scale), x1 + 1, vpRight);
                int y1 = projectStart(offsetY, p.minZ(), minZ, scale, VIEWPORT_Y, vpBottom - 1);
                int y2 = clamp((int) Math.round(offsetY + (p.maxZ() + 1L - minZ) * scale), y1 + 1, vpBottom);
                int cw = Math.min(Math.max(1, x2 - x1), vpRight - x1);
                int ch = Math.min(Math.max(1, y2 - y1), vpBottom - y1);
                if (cw <= 0 || ch <= 0) continue;

                g.setColor(p.isOwned() ? COLOR_SOLD : COLOR_FREE);
                g.fillRect(x1, y1, cw, ch);

                if (cw >= 3 && ch >= 3) {
                    g.setColor(COLOR_PLOT_BORDER);
                    g.drawRect(x1, y1, cw - 1, ch - 1);
                }

                String label = fitPlotLabel(p.id(), cw, ch, fm);
                if (label != null) {
                    Shape plotClip = g.getClip();
                    g.setClip(x1 + 1, y1 + 1, Math.max(0, cw - 2), Math.max(0, ch - 2));
                    try {
                        int tx = x1 + (cw - fm.stringWidth(label)) / 2;
                        int ty = y1 + (ch + fm.getAscent() - fm.getDescent()) / 2;
                        g.setColor(Color.WHITE);
                        g.drawString(label, tx, ty);
                    } finally {
                        g.setClip(plotClip);
                    }
                }
            }
        } finally {
            g.setClip(prevClip);
        }
    }

    static String fitPlotLabel(String rawId, int cw, int ch, FontMetrics fm) {
        if (rawId == null || rawId.isEmpty() || fm == null) return null;
        int ascent = fm.getAscent();
        if (ch < ascent + 2) return null;

        int fullW = fm.stringWidth(rawId);
        if (cw >= fullW + 2) {
            return rawId;
        }
        if (cw < 14 || ch < 10) {
            return null;
        }
        String suffix = "..";
        int maxTextWidth = cw - 2;
        if (fm.stringWidth(suffix) > maxTextWidth) {
            return null;
        }
        for (int len = rawId.length() - 1; len >= 1; len--) {
            String candidate = rawId.substring(0, len) + suffix;
            if (fm.stringWidth(candidate) <= maxTextWidth) {
                return candidate;
            }
        }
        return null;
    }

    private static void drawLegendFooter(Graphics2D g) {
        g.setColor(COLOR_BAR);
        g.fillRect(0, LEGEND_Y, MAP_SIZE, MAP_SIZE - LEGEND_Y);

        Font legendFont = new Font(Font.SANS_SERIF, Font.PLAIN, 7);
        g.setFont(legendFont);
        FontMetrics fm = g.getFontMetrics();

        record LegendEntry(String label, Color color) {}
        List<LegendEntry> entries = List.of(
                new LegendEntry("Free", COLOR_FREE),
                new LegendEntry("Sold", COLOR_SOLD),
                new LegendEntry("Road", COLOR_ROAD),
                new LegendEntry("Public", COLOR_PUBLIC)
        );

        int swatchSize = 4;
        int swatchTextGap = 2;
        int totalEntriesWidth = 0;
        int[] itemWidths = new int[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            itemWidths[i] = swatchSize + swatchTextGap + fm.stringWidth(entries.get(i).label());
            totalEntriesWidth += itemWidths[i];
        }

        int availableWidth = 120; // x = 4..124
        int startX = 4;
        int gap = Math.max(2, (availableWidth - totalEntriesWidth) / Math.max(1, entries.size() - 1));
        int x = startX;
        int swatchY = LEGEND_Y + 3; // y = 120..123
        int textY = LEGEND_Y + 8;   // baseline inside 117..127

        for (int i = 0; i < entries.size(); i++) {
            LegendEntry entry = entries.get(i);
            if (x + swatchSize > 124) break;

            g.setColor(entry.color());
            g.fillRect(x, swatchY, swatchSize, swatchSize);

            int textX = x + swatchSize + swatchTextGap;
            g.setColor(new Color(225, 232, 238));
            Shape prevClip = g.getClip();
            g.setClip(textX, LEGEND_Y, Math.max(0, 125 - textX), MAP_SIZE - LEGEND_Y);
            try {
                g.drawString(entry.label(), textX, textY);
            } finally {
                g.setClip(prevClip);
            }
            x += itemWidths[i] + gap;
        }
    }

    private static BufferedImage renderErrorImage() {
        BufferedImage image = new BufferedImage(MAP_SIZE, MAP_SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setColor(COLOR_BG);
            g.fillRect(0, 0, MAP_SIZE, MAP_SIZE);
            g.setColor(Color.RED);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 8));
            g.drawString("MAP DATA ERROR", 8, 64);
        } finally {
            g.dispose();
        }
        return image;
    }

    private static int projectStart(double offset, int coord, int origin, double scale, int minPx, int maxInclusivePx) {
        return clamp((int) Math.floor(offset + (coord - (long) origin) * scale), minPx, maxInclusivePx);
    }

    private static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }
}
