package qa.officeshell.labqa;
import java.util.BitSet;
/** One bounded immutable descriptor's successful byte delivery, not merely open. */
final class EpubImageDelivery {
 /** Exact selected+1 and unrelated unchanged across the remaining case. */
 static final class ExpectedCounts {
  private final long validBefore,wrongBefore,validExpected,wrongExpected;
  ExpectedCounts(boolean valid,long baselineValid,long baselineWrong){if(baselineValid<0||baselineWrong<0)throw new IllegalArgumentException("DELIVERY_BASELINE");validBefore=baselineValid;wrongBefore=baselineWrong;validExpected=valid?Math.addExact(baselineValid,1):baselineValid;wrongExpected=valid?baselineWrong:Math.addExact(baselineWrong,1);}
  boolean possible(long v,long w){return v>=validBefore&&v<=validExpected&&w>=wrongBefore&&w<=wrongExpected;}
  boolean exact(long v,long w){return v==validExpected&&w==wrongExpected;}
 }
 private final byte[] bytes;private final BitSet covered;private boolean failed,released;
 EpubImageDelivery(byte[] input){if(input==null||input.length==0||input.length>2*1024*1024)throw new IllegalArgumentException("DELIVERY_BOUND");bytes=input.clone();covered=new BitSet(bytes.length);}
 synchronized long size(){return bytes.length;}
 synchronized int read(long offset,int requested,byte[] target){if(released||failed||offset<0||offset>bytes.length||requested<0||target==null||requested>target.length){failed=true;throw new IllegalArgumentException("DELIVERY_READ");}int start=(int)offset,n=Math.min(requested,bytes.length-start);System.arraycopy(bytes,start,target,0,n);covered.set(start,start+n);return n;}
 synchronized void fail(){failed=true;}
 synchronized boolean release(){if(released)return false;released=true;boolean verified=!failed&&covered.nextClearBit(0)>=bytes.length;java.util.Arrays.fill(bytes,(byte)0);return verified;}
}
