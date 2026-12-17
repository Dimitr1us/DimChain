package mpi;

import java.lang.reflect.Array;
import java.util.concurrent.*;

// TEST ONLY. In-process model of the three collective operations used by Dimcoin.
// Never add this folder to the normal project classpath or distribute it as MPJ.
public final class MPI {
    public static final Object INT=new Object(), LONG=new Object(), BYTE=new Object();
    public static final Comm COMM_WORLD=new Comm();
    private static final ThreadLocal<Integer> rank=new ThreadLocal<>();
    private static int size;
    private static CyclicBarrier barrier;
    private static Object[] buffers;
    private static void waitForRanks() throws Exception { barrier.await(10,TimeUnit.SECONDS); }
    public static String[] Init(String[] a){return a;}
    public static void Finalize(){}
    public static final class Comm {
        public int Rank(){return rank.get();}
        public int Size(){return size;}
        public void Bcast(Object data,int offset,int count,Object type,int root)throws Exception{
            if(Rank()==root) buffers[root]=copy(data,offset,count);
            waitForRanks();
            System.arraycopy(buffers[root],0,data,offset,count);
            waitForRanks();
        }
        public void Gather(Object send,int so,int sc,Object st,Object recv,int ro,int rc,Object rt,int root)throws Exception{
            if(sc!=rc)throw new AssertionError("count mismatch");
            buffers[Rank()]=copy(send,so,sc);
            waitForRanks();
            if(Rank()==root)for(int r=0;r<size;r++)System.arraycopy(buffers[r],0,recv,ro+r*rc,rc);
            waitForRanks();
        }
    }
    private static Object copy(Object data,int offset,int count){
        Object result=Array.newInstance(data.getClass().getComponentType(),count);
        System.arraycopy(data,offset,result,0,count);return result;
    }
    @FunctionalInterface public interface Task{void run()throws Exception;}
    public static void simulate(int n, Task task)throws Exception{
        size=n;barrier=new CyclicBarrier(n);buffers=new Object[n];
        ExecutorService ex=Executors.newFixedThreadPool(n);
        try{
            Future<?>[] futures=new Future<?>[n];
            for(int r=0;r<n;r++){final int id=r;futures[r]=ex.submit(()->{rank.set(id);task.run();return null;});}
            for(Future<?> f:futures)f.get(30,TimeUnit.SECONDS);
        }finally{ex.shutdownNow();}
    }
}
