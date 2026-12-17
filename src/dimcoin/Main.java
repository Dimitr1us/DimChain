package dimcoin;

import mpi.MPI;
import javax.swing.*;
import java.nio.file.*;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Main {
    record Job(Ledger.Block block,AtomicBoolean cancel) {}
    public static void main(String[] args) throws Exception {
        String[] userArgs=MPI.Init(args);
        int rank=MPI.COMM_WORLD.Rank(), size=MPI.COMM_WORLD.Size();
        MpiMiner mpi=new MpiMiner(rank,size);
        try {
            if(rank!=0) { mpi.worker(); return; }
            if(Arrays.asList(userArgs).contains("--mpi-test")) {
                mpi.command(MpiMiner.MINE);
                Mining.Result r=mpi.mine("DIMCOIN-MPI-TEST|",4,()->false,null);
                if(r.nonce()<0 || !Crypto.hash("DIMCOIN-MPI-TEST|"+r.nonce()).startsWith("0000"))
                    throw new AssertionError("Invalid proof of work");
                System.out.printf("MPI TEST OK: ranks=%d nonce=%d attempts=%d rate=%.1f H/s%n",size,r.nonce(),r.total(),r.rate());
                System.out.println("Rank attempts: "+Arrays.toString(r.attempts()));
                mpi.command(MpiMiner.MINE);
                Mining.Result cancelled=mpi.mine("DIMCOIN-CANCEL-TEST|",4,()->true,null);
                if(cancelled.nonce()!=-1) throw new AssertionError("Cancellation not observed");
                System.out.println("MPI CANCEL OK");
                mpi.command(MpiMiner.STOP);
                return;
            }
            Storage storage=new Storage(Path.of("data","dimcoin.dat"));
            BlockingQueue<Job> queue=new LinkedBlockingQueue<>();
            Dashboard[] gui=new Dashboard[1];
            try {
                Ledger ledger=storage.load();
                SwingUtilities.invokeAndWait(()->{
                    gui[0]=new Dashboard(ledger,storage,size,queue);
                    gui[0].setVisible(true);
                });
            } catch(Exception e) {
                e.printStackTrace();
                mpi.command(MpiMiner.STOP);
                if(!java.awt.GraphicsEnvironment.isHeadless())
                    JOptionPane.showMessageDialog(null,"Не удалось открыть Dimcoin:\n"+e.getMessage(),"Ошибка запуска",JOptionPane.ERROR_MESSAGE);
                return;
            }
            for(;;) {
                Job job=queue.take();
                if(job.block()==null) { mpi.command(MpiMiner.STOP); break; }
                mpi.command(MpiMiner.MINE);
                Mining.Result r=mpi.mine(job.block().prefix(),job.block().difficulty(),job.cancel()::get,
                    result->SwingUtilities.invokeLater(()->gui[0].progress(result)));
                SwingUtilities.invokeAndWait(()->gui[0].complete(job.block(),r));
            }
        } finally { MPI.Finalize(); }
    }
}
