package dimcoin;

import mpi.MPI;

public final class MpiSimulationTest {
    public static void main(String[] args)throws Exception{
        for(int ranks:new int[]{1,4,8}){
            MPI.simulate(ranks,()->Main.main(new String[]{"--mpi-test"}));
            System.out.println("SIMULATION OK: "+ranks+" ranks");
        }
    }
}
