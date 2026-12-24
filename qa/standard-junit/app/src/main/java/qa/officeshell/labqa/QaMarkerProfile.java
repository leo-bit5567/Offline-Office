package qa.officeshell.labqa;

/** Test-only synthetic fixture calibration, never a production device requirement. */
final class QaMarkerProfile {
    static final int WIDTH=944,HEIGHT=1890,DPI=420;
    static final float DENSITY=2.625f;
    static boolean screenshot(int width,int height){return width==WIDTH&&height==HEIGHT;}
    static boolean density(float density){return Float.isFinite(density)&&Math.abs(density-DENSITY)<.001f;}
    static boolean metrics(int dpi,float density){return dpi==DPI&&density(density);}
    private QaMarkerProfile(){}
}
