package dimcoin;

import java.math.BigDecimal;
import java.security.KeyPair;
import java.util.*;

final class Ledger {
    static final long UNIT = 100, FEE = 10, INITIAL_REWARD = 50 * UNIT, MAX_SUPPLY = 10_000_000L * UNIT;
    static final int HALVING = 100, DIFFICULTY = 4;
    static final String ZERO = "0".repeat(64);

    record Wallet(String name, String publicKey, String privateKey) {
        String address() { return Crypto.address(publicKey); }
        @Override public String toString() { return name + " · " + address().substring(0, 10); }
        static Wallet create(String name) {
            KeyPair k = Crypto.keys();
            return new Wallet(name, Crypto.encode(k.getPublic().getEncoded()), Crypto.encode(k.getPrivate().getEncoded()));
        }
    }

    record Tx(String id, String from, String to, long amount, long fee, String publicKey, String signature) {
        String payload() { return String.join("|", "DMC-TX-1", id, from, to, Long.toString(amount), Long.toString(fee), publicKey); }
        String hash() { return Crypto.hash(payload() + "|" + signature); }
        boolean authentic() {
            try {
                return UUID.fromString(id).toString().equals(id) && Crypto.validAddress(from)
                    && Crypto.validAddress(to) && !from.equals(to) && amount > 0 && amount <= MAX_SUPPLY
                    && fee == FEE && from.equals(Crypto.address(publicKey))
                    && Crypto.verify(publicKey, payload(), signature);
            } catch (RuntimeException e) { return false; }
        }
        static Tx create(Wallet w, String to, long amount) {
            Tx t = new Tx(UUID.randomUUID().toString(), w.address(), to, amount, FEE, w.publicKey(), "");
            return new Tx(t.id, t.from, t.to, t.amount, t.fee, t.publicKey, Crypto.sign(w.privateKey(), t.payload()));
        }
    }

    record Block(int height, long timestamp, String previous, String miner, long subsidy,
                 int difficulty, List<Tx> transactions, String merkle, long nonce, String hash) {
        Block { transactions = List.copyOf(transactions); }
        static String root(List<Tx> txs) { return Crypto.merkle(txs.stream().map(Tx::hash).toList()); }
        String prefix() {
            return String.join("|", "DMC-BLOCK-1", Integer.toString(height), Long.toString(timestamp),
                previous, miner, Long.toString(subsidy), Integer.toString(difficulty), merkle) + "|";
        }
        Block seal(long n) {
            return new Block(height, timestamp, previous, miner, subsidy, difficulty, transactions, merkle, n,
                Crypto.hash(prefix() + n));
        }
        static Block genesis() {
            return new Block(0, 0, ZERO, ZERO, 0, 0, List.of(), root(List.of()), 0, "").seal(0);
        }
    }

    final List<Wallet> wallets = new ArrayList<>();
    final List<Block> chain = new ArrayList<>(List.of(Block.genesis()));
    final List<Tx> pending = new ArrayList<>();

    static long reward(int height, long issued) {
        int era = height / HALVING; // block 100 is first halving
        return Math.max(0, Math.min(era >= 63 ? 0 : INITIAL_REWARD >> era, MAX_SUPPLY - issued));
    }
    static String money(long cents) { return BigDecimal.valueOf(cents, 2).toPlainString(); }
    static long parseMoney(String amount) {
        long n = new BigDecimal(amount.trim().replace(',', '.')).movePointRight(2).longValueExact();
        if (n <= 0 || n > MAX_SUPPLY) throw new IllegalArgumentException("Сумма должна быть положительной и не превышать лимит.");
        return n;
    }
    private static void require(boolean condition, String reason) {
        if (!condition) throw new IllegalArgumentException(reason);
    }
    static final class State {
        final Map<String,Long> balances = new HashMap<>();
        final Set<String> seen = new HashSet<>();
        long issued;
        long balance(String a) { return balances.getOrDefault(a, 0L); }
        void credit(String a,long n) { balances.put(a, Math.addExact(balance(a),n)); }
        void apply(Tx t) {
            require(t.authentic(), "Недействительная транзакция или подпись");
            require(!seen.contains(t.id), "Повторная транзакция");
            long cost = Math.addExact(t.amount,t.fee);
            require(balance(t.from) >= cost, "Недостаточно средств");
            seen.add(t.id);
            credit(t.from,-cost);
            credit(t.to,t.amount);
        }
    }

    State replay() {
        require(!chain.isEmpty() && chain.get(0).equals(Block.genesis()), "Некорректный genesis-блок");
        State s = new State();
        for (int i=1;i<chain.size();i++) {
            Block b=chain.get(i), prev=chain.get(i-1);
            require(b.height==i && b.previous.equals(prev.hash) && b.timestamp>=prev.timestamp, "Нарушена связь блоков: "+i);
            require(b.difficulty==DIFFICULTY && b.nonce>=0 && Crypto.validAddress(b.miner), "Некорректный заголовок: "+i);
            require(b.merkle.equals(Block.root(b.transactions)), "Неверный Merkle root: "+i);
            require(b.hash.equals(Crypto.hash(b.prefix()+b.nonce)) && b.hash.startsWith("0".repeat(DIFFICULTY)), "Недействительный PoW: "+i);
            require(b.subsidy==reward(i,s.issued), "Некорректная награда: "+i);
            long fees=0;
            for (Tx t:b.transactions) { s.apply(t); fees=Math.addExact(fees,t.fee); }
            s.credit(b.miner,Math.addExact(b.subsidy,fees));
            s.issued=Math.addExact(s.issued,b.subsidy);
        }
        return s;
    }

    void validate() {
        State s=replay();
        for(Tx t:pending) s.apply(t);
        Set<String> addresses=new HashSet<>();
        for(Wallet w:wallets) {
            require(!w.name.isBlank() && addresses.add(w.address()),"Некорректный кошелёк");
            require(Crypto.verify(w.publicKey,"DMC wallet check",Crypto.sign(w.privateKey,"DMC wallet check")),"Ключи кошелька не совпадают");
        }
    }
    long confirmed(String address) { return replay().balance(address); }
    long available(String address) {
        long result=confirmed(address);
        for(Tx t:pending) if(t.from.equals(address)) result=Math.subtractExact(result,Math.addExact(t.amount,t.fee));
        return result;
    }
    Wallet createWallet(String name) {
        require(name!=null && !name.isBlank() && name.length()<=80,"Введите имя (1–80 символов)");
        Wallet w=Wallet.create(name.strip()); wallets.add(w); return w;
    }
    Tx send(Wallet sender,String to,long amount) {
        require(wallets.contains(sender), "Кошелёк отправителя не найден");
        require(Crypto.validAddress(to) && !sender.address().equals(to),"Введите другой корректный адрес (64 hex-символа)");
        require(amount>0 && amount<=MAX_SUPPLY && available(sender.address())>=Math.addExact(amount,FEE),"Недостаточно доступных средств");
        Tx t=Tx.create(sender,to,amount);
        State s=replay();
        for(Tx p:pending) s.apply(p);
        s.apply(t);
        pending.add(t);
        return t;
    }
    Block candidate(String miner) {
        require(Crypto.validAddress(miner),"Некорректный адрес майнера");
        State s=replay();
        for(Tx p:pending) s.apply(p);
        int height=chain.size();
        List<Tx> txs=List.copyOf(pending);
        Block tip=chain.get(chain.size()-1);
        return new Block(height,Math.max(System.currentTimeMillis(),tip.timestamp),tip.hash,miner,
                reward(height,s.issued),DIFFICULTY,txs,Block.root(txs),-1,"");
    }
    void commit(Block b) {
        require(b.transactions.equals(pending),"Мемпул изменился во время майнинга");
        chain.add(b);
        try { replay(); }
        catch(RuntimeException e) { chain.remove(chain.size()-1); throw e; }
        pending.clear();
    }
}
