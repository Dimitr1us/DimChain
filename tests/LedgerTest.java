package dimcoin;

import java.nio.file.*;
import java.util.*;

public final class LedgerTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void rejects(Runnable r,String message){try{r.run();throw new AssertionError(message);}catch(IllegalArgumentException expected){}}
    private static Ledger.Block mine(Ledger.Block b){
        for(long round=0;;round++){
            var w=Mining.search(b.prefix(),b.difficulty(),0,1,round,Mining.BATCH);
            if(w.nonce()>=0)return b.seal(w.nonce());
        }
    }
    public static void main(String[] args)throws Exception{
        check(Crypto.hash("abc").equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"),"SHA-256 vector");
        var l=new Ledger(); l.validate();
        var a=l.createWallet("Alice");var b=l.createWallet("Bob");
        check(l.confirmed(a.address())==0,"initial balance");
        rejects(()->l.send(a,b.address(),100),"overspend accepted");
        l.commit(mine(l.candidate(a.address())));
        check(l.confirmed(a.address())==5000,"mining reward");
        var tx=l.send(a,b.address(),1000);
        check(tx.authentic(),"signature");
        var bad=new Ledger.Tx(tx.id(),tx.from(),tx.to(),tx.amount()+1,tx.fee(),tx.publicKey(),tx.signature());
        check(!bad.authentic(),"tampered signature");
        check(l.available(a.address())==3990 && l.confirmed(b.address())==0,"pending reservation");
        rejects(()->l.send(a,b.address(),4000),"pending overspend");
        l.pending.add(tx);rejects(l::validate,"duplicate accepted");l.pending.remove(l.pending.size()-1);
        l.commit(mine(l.candidate(b.address())));
        check(l.confirmed(a.address())==3990 && l.confirmed(b.address())==6010,"transfer + fees");
        check(l.replay().issued==10000,"fees minted");
        var last=l.chain.get(l.chain.size()-1);
        l.chain.set(l.chain.size()-1,new Ledger.Block(last.height(),last.timestamp(),last.previous(),last.miner(),last.subsidy(),last.difficulty(),last.transactions(),"bad",last.nonce(),last.hash()));
        rejects(l::validate,"corrupt block accepted");l.chain.set(l.chain.size()-1,last);
        check(Ledger.reward(99,0)==5000 && Ledger.reward(100,0)==2500 && Ledger.reward(200,0)==1250,"halving");
        check(Ledger.reward(1,Ledger.MAX_SUPPLY-1)==1 && Ledger.reward(1,Ledger.MAX_SUPPLY)==0,"cap");
        String x=Crypto.hash("a"),y=Crypto.hash("b"),z=Crypto.hash("c");
        check(Crypto.merkle(List.of(x,y,z)).equals(Crypto.hash(Crypto.hash(x+y)+Crypto.hash(z+z))),"Merkle odd leaf");
        l.send(b,a.address(),250);
        Path dir=Files.createTempDirectory("dmc-test");
        try{
            Storage storage=new Storage(dir.resolve("chain.dat"));storage.save(l);
            Ledger loaded=storage.load();loaded.validate();
            check(loaded.chain.equals(l.chain)&&loaded.pending.equals(l.pending)&&loaded.wallets.equals(l.wallets),"storage roundtrip");
            check(loaded.available(b.address())==5750,"pending persisted");
            Files.write(storage.path(),new byte[]{0,0});try{storage.load();throw new AssertionError("corrupt file accepted");}catch(java.io.IOException expected){}
        }finally{Files.deleteIfExists(dir.resolve("chain.dat"));Files.delete(dir);}
        check(Ledger.parseMoney("0,10")==10,"money parse");
        try{Ledger.parseMoney("0.001");throw new AssertionError("fractional cents accepted");}catch(ArithmeticException expected){}
        // No overlap between ranks or batches on a deliberately impossible target.
        Set<Long> nonces=new HashSet<>();
        for(int round=0;round<3;round++)for(int rank=0;rank<4;rank++) {
            for(int i=0;i<10;i++)check(nonces.add(Mining.nonceAt(rank,4,round,10,i)),"overlapping Nonce");
            var w=Mining.search("test",64,rank,4,round,10);check(w.nonce()==-1&&w.attempts()==10,"batch");
        }
        check(nonces.size()==120 && Collections.min(nonces)==0 && Collections.max(nonces)==119,"Nonce coverage");
        System.out.println("LEDGER TEST OK: SHA-256, ECDSA, Merkle, PoW, balances, fees, replay, halving, persistence, invalid data");
    }
}
