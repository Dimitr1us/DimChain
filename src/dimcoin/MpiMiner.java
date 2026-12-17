package dimcoin;

import mpi.MPI;
import java.nio.charset.StandardCharsets;
import java.util.function.*;

final class MpiMiner {
    static final int STOP=0,MINE=1;
    private final int rank,size;
    MpiMiner(int rank,int size) { this.rank=rank;this.size=size; }

    int command(int rootCommand) throws Exception {
        int[] c={rootCommand};
        MPI.COMM_WORLD.Bcast(c,0,1,MPI.INT,0);
        return c[0];
    }
    Mining.Result mine(String header,int difficulty,BooleanSupplier cancel,Consumer<Mining.Result> progress) throws Exception {
        byte[] prefix=rank==0?header.getBytes(StandardCharsets.UTF_8):new byte[0];
        int[] meta={prefix.length,difficulty};
        MPI.COMM_WORLD.Bcast(meta,0,2,MPI.INT,0);
        if(rank!=0) prefix=new byte[meta[0]];
        MPI.COMM_WORLD.Bcast(prefix,0,prefix.length,MPI.BYTE,0);
        String p=new String(prefix,StandardCharsets.UTF_8);
        long[] attempts=new long[size], nanos=new long[size];
        long start=System.nanoTime();
        long[] recv=new long[3*size], decision={-2};
        for(long round=0;;round++) {
            Mining.Work w=Mining.search(p,meta[1],rank,size,round,Mining.BATCH);
            long[] send={w.nonce(),w.attempts(),w.nanos()};
            MPI.COMM_WORLD.Gather(send,0,3,MPI.LONG,recv,0,3,MPI.LONG,0);
            if(rank==0) {
                long best=-2;
                for(int r=0;r<size;r++) {
                    long n=recv[r*3];
                    attempts[r]+=recv[r*3+1];
                    nanos[r]+=recv[r*3+2];
                    if(n>=0 && (best<0 || n<best)) best=n;
                }
                decision[0]=cancel.getAsBoolean()?-1:best;
            }
            MPI.COMM_WORLD.Bcast(decision,0,1,MPI.LONG,0);
            if(rank==0) {
                Mining.Result result=new Mining.Result(decision[0],attempts.clone(),nanos.clone(),System.nanoTime()-start);
                if(decision[0]!=-2) return result;
                if(round%4==0 && progress!=null) progress.accept(result);
            } else if(decision[0]!=-2) return null;
        }
    }
    void worker() throws Exception {
        while(command(STOP)==MINE) mine(null,0,null,null);
    }
}
