package dev.starlit.weave;

import net.minecraft.client.gui.GuiGraphics;

/** Pixel-line artwork shared by the codex, both wheels and the HUD. */
final class Glyphs {
    private Glyphs() {}

    static void line(GuiGraphics g, int x, int y, int xx, int yy, int c) {
        if (x == xx || y == yy) {
            g.fill(Math.min(x, xx), Math.min(y, yy), Math.max(x, xx) + 1, Math.max(y, yy) + 1, c);
            return;
        }
        int n = Math.max(Math.abs(x - xx), Math.abs(y - yy));
        for (int i = 0; i <= n; i++) {
            int px = x + Math.round((xx - x) * i / (float)n);
            int py = y + Math.round((yy - y) * i / (float)n);
            g.fill(px, py, px + 1, py + 1, c);
        }
    }

    private static void path(GuiGraphics g, int x, int y, int c, int... p) {
        for (int j = 2; j < p.length; j += 2) {
            line(g, x + p[j-2], y + p[j-1], x + p[j], y + p[j+1], c);
        }
    }

    static void star(GuiGraphics g, int x, int y, int r, int c) {
        line(g, x - r, y, x + r, y, c);
        line(g, x, y - r, x, y + r, c);
        if (r > 2) g.fill(x-1, y-1, x+2, y+2, c);
    }

    static void diamond(GuiGraphics g, int x, int y, int r, int c) {
        path(g,x,y,c, 0,-r, r,0, 0,r, -r,0, 0,-r);
    }

    static void panel(GuiGraphics g, int left, int top, int w, int h, int color) {
        g.fill(left+2, top, left+w-2, top+1, color);
        g.fill(left+1, top+1, left+w-1, top+2, color);
        g.fill(left, top+2, left+w, top+h-2, color);
        g.fill(left+1, top+h-2, left+w-1, top+h-1, color);
        g.fill(left+2, top+h-1, left+w-2, top+h, color);
    }

    static void disc(GuiGraphics g, int x, int y, int r, int c) {
        for (int j = -r; j <= r; j++) {
            int dx = (int)Math.sqrt((r+.35)*(r+.35) - j*j);
            g.fill(x - dx, y + j, x + dx + 1, y + j + 1, c);
        }
    }

    static void circle(GuiGraphics g, int x, int y, int r, int c) {
        int lim = (int)Math.ceil(r / Math.sqrt(2));
        for (int j = -lim; j <= lim; j++) {
            int dx = (int)Math.round(Math.sqrt(r*r - j*j));
            g.fill(x+dx,y+j,x+dx+1,y+j+1,c);
            g.fill(x-dx,y+j,x-dx+1,y+j+1,c);
            g.fill(x+j,y+dx,x+j+1,y+dx+1,c);
            g.fill(x+j,y-dx,x+j+1,y-dx+1,c);
        }
    }

    // Five distinct signs. The Arabic numerals shown under the keys are input hints.
    static void rune(GuiGraphics g, int id, int x, int y, int c) {
        switch (id) {
            case 1 -> {
                path(g,x,y,c, -4,1, 0,-5, 4,1, -4,1);
                line(g,x,y-1,x,y+5,c);
            }
            case 2 -> {
                path(g,x,y,c, 3,-5, -3,-1, 3,1, -3,5);
                line(g,x-3,y-5,x-3,y-4,c);
                line(g,x+3,y+4,x+3,y+5,c);
            }
            case 3 -> {
                path(g,x,y,c, -4,-4, -4,-2, 0,2, 4,-2, 4,-4);
                line(g,x,y-5,x,y+5,c);
            }
            case 4 -> {
                diamond(g,x,y-1,4,c);
                line(g,x-3,y+5,x+3,y+5,c);
                line(g,x,y-1,x,y-1,c);
            }
            case 5 -> {
                path(g,x,y,c, -4,4, -4,-1, 0,-5, 4,-1, 4,4);
                path(g,x,y,c, -2,0, 0,2, 2,0);
                line(g,x,y+2,x,y+5,c);
            }
            default -> star(g,x,y,1,c);
        }
    }

    static void vessel(GuiGraphics g, int id, int x, int y, int c) {
        switch (id) {
            case 0 -> {
                diamond(g,x,y-4,3,c);
                path(g,x,y,c, -6,6, -5,3, 0,1, 5,3, 6,6);
            }
            case 1 -> {
                diamond(g,x,y,7,c);
                star(g,x,y,3,c);
            }
            case 2, 3 -> {
                path(g,x,y,c, -6,0, -6,-6, -2,-3, 2,-3, 6,-6, 6,0, 3,4, 0,6, -3,4, -6,0);
                line(g,x-3,y,x-2,y+1,c);
                line(g,x+3,y,x+2,y+1,c);
                line(g,x-1,y+3,x+1,y+3,c);
                if (id == 3) {
                    line(g,x-4,y+2,x-8,y+3,c);
                    line(g,x+4,y+2,x+8,y+3,c);
                }
            }
            case 4 -> {
                path(g,x,y,c, -8,-5,-4,-4,0,0,4,-4,8,-5,6,2,3,2,0,6,-3,2,-6,2,-8,-5);
                line(g,x,y-3,x,y+3,c);
            }
            case 5 -> {
                path(g,x,y,c, -8,0,-3,-4,1,-4,4,-1,8,-4,8,4,4,1,1,4,-3,4,-8,0);
                star(g,x-3,y,1,c);
            }
            case 7 -> {
                path(g,x,y,c, -6,4,-3,1,0,-1,3,1,6,4,5,6,0,5,-5,6,-6,4);
                for(int side:new int[]{-1,1}) {
                    diamond(g,x+side*2,y-5,1,c);
                    diamond(g,x+side*6,y-2,1,c);
                }
            }
            case 6 -> {
                path(g,x,y,c, -2,-1,-5,-7,-2,-7,0,-2,2,-7,5,-7,2,-1,5,2,2,6,-2,6,-5,2,-2,-1);
                line(g,x-2,y+2,x-2,y+2,c);
                line(g,x+2,y+2,x+2,y+2,c);
            }
        }
    }

    static void spell(GuiGraphics g, int id, int x, int y, int c) {
        switch (id) {
            case 0 -> { // feather
                path(g,x,y,c, -4,4,-4,0,2,-6,7,-7,6,-2,3,1,0,1,1,2,-1,4,-4,4);
                line(g,x-7,y+7,x+4,y-4,c);
                line(g,x-2,y+7,x+5,y+7,c);
            }
            case 1 -> {
                path(g,x,y,c, 0,-7,6,-7,0,-1,5,-1,-4,7,-1,1,-6,1,0,-7);
                star(g,x-6,y-5,1,c);
            }
            case 2 -> {
                path(g,x,y,c, -6,-5,0,-7,6,-5,6,0,4,4,0,7,-4,4,-6,0,-6,-5);
                diamond(g,x,y-1,3,c);
            }
            case 3 -> {
                star(g,x,y,3,c);
                for (int s : new int[]{-1,1}) {
                    path(g,x,y,c, s*4,-4,s*7,0,s*4,4);
                    line(g,x+2*s,y-6,x+4*s,y-7,c);
                    line(g,x+2*s,y+6,x+4*s,y+7,c);
                }
            }
            case 4 -> {
                path(g,x,y,c, 0,-3,3,-6,5,-6,7,-4,7,-1,0,6,-7,-1,-7,-4,-5,-6,-3,-6,0,-3);
                star(g,x,y,2,c);
            }
            case 5 -> {
                path(g,x,y,c, -8,0,-3,-4,3,-4,8,0,3,4,-3,4,-8,0);
                diamond(g,x,y,2,c);
                line(g,x,y-7,x,y-6,c);
                line(g,x,y+6,x,y+7,c);
            }
            case 6 -> {
                path(g,x,y,c, -4,-5,1,0,-4,5);
                path(g,x,y,c, 1,-5,6,0,1,5);
                line(g,x-8,y,x-4,y,c);
                star(g,x+6,y-5,1,c);
            }
            case 7 -> {
                path(g,x,y,c, 0,-7,5,1,5,4,2,7,-2,7,-5,4,-5,1,0,-7);
                path(g,x,y,c, -2,2,-2,3,-1,4);
                diamond(g,x+5,y-5,2,c);
            }
            case 8 -> {
                line(g,x-7,y,x+7,y,c);
                for (int s : new int[]{-1,1}) {
                    line(g,x+4*s,y-7,x-4*s,y+7,c);
                    path(g,x,y,c, 7*s,-2,5*s,0,7*s,2);
                    path(g,x,y,c, -5,4*s,-2,4*s,-1,7*s);
                    path(g,x,y,c, 5,4*s,2,4*s,1,7*s);
                }
            }
            case 9 -> {
                path(g,x,y,c, -5,5,-6,2,-4,-4,-3,-1,-1,-3,0,-7,4,-3,6,2,4,6,0,7,-5,5);
                path(g,x,y,c, -2,4,0,0,2,4);
            }
            case 10 -> {
                path(g,x,y,c, 7,-2,7,2,3,6,-2,6,-6,2,-6,-3,-3,-6,2,-6,4,-4,4,0,1,3,-1,3,-3,1,-3,-2,1,-2,1,0,0,0);
            }
            case 11 -> {
                star(g,x,y,4,c);
                line(g,x+3,y-3,x+7,y-7,c);
                line(g,x-7,y+3,x-5,y+1,c);
                line(g,x+2,y+7,x+6,y+3,c);
                star(g,x-5,y-5,1,c);
            }
        }
    }
}
