package dimcoin;

import java.security.MessageDigest;
import java.util.Arrays;

final class Mining {
    static final int BATCH=4096;
    record Work(long nonce,long attempts,long nanos) {}
    record Result(long nonce,long[] attempts,long[] nanos,long wallNanos) {
        long total() { return Arrays.stream(attempts).sum(); }
        double rate() { return total() / Math.max(wallNanos / 1e9, 1e-9); }
    }

    static long nonceAt(int rank,int size,long round,int batch,int i) {
        return Math.addExact(Math.addExact(Math.multiplyExact(Math.multiplyExact(round,(long)batch),size),rank),Math.multiplyExact((long)i,size));
    }

    // Distinct arithmetic progression per rank, even across batches.
    static Work search(String prefix,int difficulty,int rank,int size,long round,int batch) {
        long started=System.nanoTime(), tries=0;
        long first=nonceAt(rank,size,round,batch,0);
        byte[] base=Crypto.bytes(prefix);
        MessageDigest md=Crypto.digest();
        for(int i=0;i<batch;i++) {
            long n=Math.addExact(first,Math.multiplyExact((long)i,size));
            md.update(base);
            byte[] hash=md.digest(Crypto.bytes(Long.toString(n)));
            tries++;
            if(Crypto.meets(hash,difficulty)) return new Work(n,tries,System.nanoTime()-started);
        }
        return new Work(-1,tries,System.nanoTime()-started);
    }
}
