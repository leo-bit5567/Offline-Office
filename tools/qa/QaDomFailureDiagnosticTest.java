package qa.officeshell.labqa;

/** Pure decision controls; no Android runtime or WebView method invoked. */
final class QaDomFailureDiagnosticTest {
    private static int assertions;
    private static void check(boolean value){assertions++;if(!value)throw new AssertionError("case "+assertions);}
    static QaCharacterMarkerLocator.Result ax(QaCharacterMarkerLocator.ResultCode code,QaVirtualAncestorPolicy.Path path,QaCharacterMarkerLocator.Pixel pixel,boolean rejected){
        return new QaCharacterMarkerLocator.Result(code,null,-1,path,pixel,false,rejected);
    }
    static QaColorMarkerLocator.Result color(QaColorMarkerLocator.Code code,QaColorMarkerLocator.Shape shape,QaColorMarkerLocator.Scale scale,QaColorMarkerLocator.Viewport viewport){
        return new QaColorMarkerLocator.Result(code,null,-1,shape,scale,viewport);
    }
    public static void main(String[] args){
        var miss=ax(QaCharacterMarkerLocator.ResultCode.NO_TEXT,QaVirtualAncestorPolicy.Path.NONE,QaCharacterMarkerLocator.Pixel.NOT_CHECKED,false);
        var off=ax(QaCharacterMarkerLocator.ResultCode.NO_TEXT,QaVirtualAncestorPolicy.Path.TARGET_OFFSCREEN,QaCharacterMarkerLocator.Pixel.NOT_CHECKED,true);
        var absent=color(QaColorMarkerLocator.Code.SHAPE_REJECTED,QaColorMarkerLocator.Shape.NO_COLOR,QaColorMarkerLocator.Scale.HIGH,QaColorMarkerLocator.Viewport.LARGE);
        var none=QaTargetRevealPolicy.Result.none();
        check(QaDomFailureDiagnostic.noRevealRow(miss,absent,none,false));
        check(QaDomFailureDiagnostic.noRevealRow(miss,absent,none,true));
        check(QaDomFailureDiagnostic.noRevealRow(off,null,none,true));
        check(!QaDomFailureDiagnostic.noRevealRow(off,null,none,false));
        check(!QaDomFailureDiagnostic.noRevealRow(off,absent,none,true));
        check(!QaDomFailureDiagnostic.noRevealRow(miss,null,none,true));
        check(!QaDomFailureDiagnostic.noRevealRow(miss,absent,null,false));
        check(!QaDomFailureDiagnostic.noRevealRow(null,absent,none,false));
        check(!QaDomFailureDiagnostic.noRevealRow(ax(miss.code,miss.path,miss.pixel,true),absent,none,false));
        for(var code:QaCharacterMarkerLocator.ResultCode.values())
            check(QaDomFailureDiagnostic.noRevealRow(ax(code,miss.path,miss.pixel,false),absent,none,false)==(code==miss.code));
        for(var path:QaVirtualAncestorPolicy.Path.values())
            check(QaDomFailureDiagnostic.noRevealRow(ax(miss.code,path,miss.pixel,false),absent,none,false)==(path==miss.path));
        for(var pixel:QaCharacterMarkerLocator.Pixel.values())
            check(QaDomFailureDiagnostic.noRevealRow(ax(miss.code,miss.path,pixel,false),absent,none,false)==(pixel==miss.pixel));
        for(var code:QaColorMarkerLocator.Code.values())
            check(QaDomFailureDiagnostic.noRevealRow(miss,color(code,absent.shape,absent.scale,absent.viewport),none,false)==(code==absent.code));
        for(var shape:QaColorMarkerLocator.Shape.values())
            check(QaDomFailureDiagnostic.noRevealRow(miss,color(absent.code,shape,absent.scale,absent.viewport),none,false)==(shape==absent.shape));
        check(!QaDomFailureDiagnostic.noRevealRow(miss,color(absent.code,absent.shape,null,absent.viewport),none,false));
        check(!QaDomFailureDiagnostic.noRevealRow(miss,color(absent.code,absent.shape,absent.scale,null),none,false));
        for(var scale:QaColorMarkerLocator.Scale.values())for(var viewport:QaColorMarkerLocator.Viewport.values())
            check(QaDomFailureDiagnostic.noRevealRow(miss,color(absent.code,absent.shape,scale,viewport),none,false)==(scale!=QaColorMarkerLocator.Scale.NOT_CHECKED&&viewport!=QaColorMarkerLocator.Viewport.NOT_CHECKED));
        for(var code:QaTargetRevealPolicy.Code.values())for(var target:QaTargetRevealPolicy.Target.values())
            check(QaDomFailureDiagnostic.noRevealRow(miss,absent,new QaTargetRevealPolicy.Result(code,target),false)==(code==none.code&&target==none.target));
        long[] times={0,250,251,1000,1001,3000,3001,Long.MAX_VALUE};String[] delays={"LE_250","LE_250","LE_1000","LE_1000","LE_3000","LE_3000","GT_3000","GT_3000"};
        for(int i=0;i<times.length;i++)check(QaDomFailureDiagnostic.requestDelay(times[i]).name().equals(delays[i]));
        float[] ratios={Float.NaN,Float.POSITIVE_INFINITY,-1,0,.99f,1,1.01f,1.5f,1.51f,2,2.01f};
        String[] bands={"INVALID","INVALID","INVALID","INVALID","LT_ONE","ONE","LE_150_PERCENT","LE_150_PERCENT","LE_200_PERCENT","LE_200_PERCENT","GT_200_PERCENT"};
        for(int j=0;j<ratios.length;j++)check(QaDomFailureDiagnostic.zoomBand(ratios[j]).name().equals(bands[j]));
        System.out.println("QA DOM failure predicate assertions: "+assertions);
    }
}
