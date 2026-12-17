package dimcoin;

import java.io.*;
import java.nio.file.*;
import java.util.*;

final class Storage {
    private final Path file;
    Storage(Path file) { this.file=file.toAbsolutePath(); }
    Path path() { return file; }
    private static final int VERSION=1, LIMIT=1_000_000;
    private static int count(DataInputStream in) throws IOException {
        int n=in.readInt();
        if(n<0 || n>LIMIT) throw new IOException("Некорректный размер списка");
        return n;
    }
    private static void tx(DataOutputStream o,Ledger.Tx t) throws IOException {
        o.writeUTF(t.id()); o.writeUTF(t.from()); o.writeUTF(t.to()); o.writeLong(t.amount()); o.writeLong(t.fee());
        o.writeUTF(t.publicKey()); o.writeUTF(t.signature());
    }
    private static Ledger.Tx tx(DataInputStream i) throws IOException {
        return new Ledger.Tx(i.readUTF(),i.readUTF(),i.readUTF(),i.readLong(),i.readLong(),i.readUTF(),i.readUTF());
    }
    Ledger load() throws IOException {
        if(!Files.exists(file)) return new Ledger();
        Ledger l=new Ledger(); l.chain.clear();
        try(DataInputStream i=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            if(!i.readUTF().equals("DIMCOIN") || i.readInt()!=VERSION) throw new IOException("Неизвестный формат файла");
            for(int n=count(i);n>0;n--) l.wallets.add(new Ledger.Wallet(i.readUTF(),i.readUTF(),i.readUTF()));
            for(int n=count(i);n>0;n--) {
                int h=i.readInt(); long time=i.readLong(); String prev=i.readUTF(), miner=i.readUTF();
                long subsidy=i.readLong(); int d=i.readInt(); List<Ledger.Tx> txs=new ArrayList<>();
                for(int m=count(i);m>0;m--) txs.add(tx(i));
                l.chain.add(new Ledger.Block(h,time,prev,miner,subsidy,d,txs,i.readUTF(),i.readLong(),i.readUTF()));
            }
            for(int n=count(i);n>0;n--) l.pending.add(tx(i));
            if(i.read()!=-1) throw new IOException("Лишние данные в файле");
            l.validate(); return l;
        } catch(RuntimeException e) { throw new IOException("Проверка сохранённого состояния не пройдена: "+e.getMessage(),e); }
    }
    void save(Ledger l) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp=Files.createTempFile(file.getParent(),"dimcoin-",".tmp");
        try {
            try(DataOutputStream o=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {
                o.writeUTF("DIMCOIN"); o.writeInt(VERSION);
                o.writeInt(l.wallets.size());
                for(var w:l.wallets) { o.writeUTF(w.name()); o.writeUTF(w.publicKey()); o.writeUTF(w.privateKey()); }
                o.writeInt(l.chain.size());
                for(var b:l.chain) {
                    o.writeInt(b.height()); o.writeLong(b.timestamp()); o.writeUTF(b.previous()); o.writeUTF(b.miner());
                    o.writeLong(b.subsidy()); o.writeInt(b.difficulty()); o.writeInt(b.transactions().size());
                    for(var t:b.transactions()) tx(o,t);
                    o.writeUTF(b.merkle()); o.writeLong(b.nonce()); o.writeUTF(b.hash());
                }
                o.writeInt(l.pending.size()); for(var t:l.pending) tx(o,t);
            }
            try { Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch(AtomicMoveNotSupportedException e) { Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(tmp); }
    }
}
