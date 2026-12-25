package dev.siege;

final class OrbBalance {
    static final int FULL=60, MAX=50;
    private OrbBalance() {}
    static int cost(int rank){return 1+rank/10;}
    static float fraction(long held){return Math.max(1,Math.min(FULL,held))/(float)FULL;}
    static float blast(int rank,long held){return .75f+fraction(held)*(2.25f+rank*.24f);}
    static int cooldown(int rank,long held){return 40+Math.round(fraction(held)*(20+rank*6));}
    static float radius(float fraction){return .045f+.205f*fraction;}
}
