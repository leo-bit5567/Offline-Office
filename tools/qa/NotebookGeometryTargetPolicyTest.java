package qa.officeshell.labqa;
/** Host-only exact identity and coordinate-domain negative controls. */
public final class NotebookGeometryTargetPolicyTest {
 private static int count;
 private static void need(boolean x){count++;if(!x)throw new AssertionError("CONTROL_"+count);}
 public static void main(String[] args){
  String app="org.example.officeshell.office.qa",entry="notebook_ink_canvas";int id=0x7f030001;
  need(NotebookGeometryTargetPolicy.resourceIdentity(id,app,app,"id",entry));
  need(!NotebookGeometryTargetPolicy.resourceIdentity(0,app,app,"id",entry));
  need(!NotebookGeometryTargetPolicy.resourceIdentity(-1,app,app,"id",entry));
  need(!NotebookGeometryTargetPolicy.resourceIdentity(id,app,"org.example.officeshell","id",entry));
  need(!NotebookGeometryTargetPolicy.resourceIdentity(id,app,app,"drawable",entry));
  need(!NotebookGeometryTargetPolicy.resourceIdentity(id,app,app,"id",entry+"_other"));
  need(!NotebookGeometryTargetPolicy.resourceIdentity(id,app,null,"id",entry));
  need(NotebookGeometryTargetPolicy.uniqueIdentity(id,1,1,true));
  need(!NotebookGeometryTargetPolicy.uniqueIdentity(id,0,1,true));
  need(!NotebookGeometryTargetPolicy.uniqueIdentity(id,1,0,true));
  need(!NotebookGeometryTargetPolicy.uniqueIdentity(id,2,1,true));
  need(!NotebookGeometryTargetPolicy.uniqueIdentity(id,1,2,true));
  need(!NotebookGeometryTargetPolicy.uniqueIdentity(id,1,1,false));
  need(!NotebookGeometryTargetPolicy.uniqueIdentity(0,1,1,true));
  need(NotebookGeometryTargetPolicy.fullLocal(true,0,0,600,800,600,800,0,0));
  // Nonzero screen origin is separate; exact local full rect still valid.
  need(NotebookGeometryTargetPolicy.fullScreen(172,301,600,800,944,1890));
  need(NotebookGeometryTargetPolicy.fullScreen(701,72,420,560,1890,944));
  need(!NotebookGeometryTargetPolicy.fullLocal(true,172,301,772,1101,600,800,0,0));
  need(!NotebookGeometryTargetPolicy.fullLocal(false,0,0,600,800,600,800,0,0));
  need(!NotebookGeometryTargetPolicy.fullLocal(true,1,0,600,800,600,800,0,0));
  need(!NotebookGeometryTargetPolicy.fullLocal(true,0,1,600,800,600,800,0,0));
  need(!NotebookGeometryTargetPolicy.fullLocal(true,0,0,599,800,600,800,0,0));
  need(!NotebookGeometryTargetPolicy.fullLocal(true,0,0,600,799,600,800,0,0));
  need(!NotebookGeometryTargetPolicy.fullLocal(true,0,0,600,800,600,800,1,0));
  need(!NotebookGeometryTargetPolicy.fullLocal(true,0,0,600,800,600,800,0,1));
  need(!NotebookGeometryTargetPolicy.fullLocal(true,0,0,90,120,90,120,0,0));
  need(!NotebookGeometryTargetPolicy.fullScreen(-1,0,600,800,944,1890));
  need(!NotebookGeometryTargetPolicy.fullScreen(345,301,600,800,944,1890));
  need(!NotebookGeometryTargetPolicy.fullScreen(172,1091,600,800,944,1890));
  need(!NotebookGeometryTargetPolicy.fullScreen(Integer.MAX_VALUE,1,600,800,944,1890));
  System.out.println("NOTEBOOK_TARGET_POLICY_PASS="+count);
 }
}
