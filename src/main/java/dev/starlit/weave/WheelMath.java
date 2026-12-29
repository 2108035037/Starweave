package dev.starlit.weave;

final class WheelMath {
    private WheelMath() {}
    static int slot(double x, double y, int count) {
        if (count <= 0 || x*x + y*y < 19*19) return -1;
        double a = Math.atan2(x, -y);
        return Math.floorMod((int)Math.round(a * count / (2*Math.PI)), count);
    }

}
