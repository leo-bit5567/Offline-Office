package qa.officeshell.labqa;

/** Pure exact identity and coordinate-domain controls for actual notebook native/AX witnesses. */
final class NotebookGeometryTargetPolicy {
    static final String ENTRY="notebook_ink_canvas";
    static boolean resourceIdentity(int id,String expectedPackage,String actualPackage,String type,String entry){
        return id>0&&expectedPackage!=null&&!expectedPackage.isEmpty()&&expectedPackage.equals(actualPackage)&&"id".equals(type)&&ENTRY.equals(entry);
    }
    static boolean uniqueIdentity(int targetId,int idCount,int descriptionCount,boolean sameObject){
        return targetId>0&&idCount==1&&descriptionCount==1&&sameObject;
    }
    // getLocalVisibleRect is in local coordinates. No screen-origin assumption or tolerance.
    static boolean fullLocal(boolean available,int l,int t,int r,int b,int w,int h,int scrollX,int scrollY){
        return available&&w>=120&&h>=120&&scrollX==0&&scrollY==0&&l==0&&t==0&&r==w&&b==h;
    }
    // Independently computed real device screen coordinates, never based on the local rectangle's origin.
    static boolean fullScreen(int x,int y,int w,int h,int screenW,int screenH){
        return w>=120&&h>=120&&x>=0&&y>=0&&screenW>0&&screenH>0&&
                (long)x+w<=screenW&&(long)y+h<=screenH;
    }
}
