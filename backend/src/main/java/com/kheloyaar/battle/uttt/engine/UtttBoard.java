package com.kheloyaar.battle.uttt.engine;

/**
 * Pure Java rules for Ultimate Tic-Tac-Toe. Seats 1 and 2 are permanent for a match. Board and cell
 * indices are 0-8, row-major (0,1,2 top row; 3,4,5 middle row; 6,7,8 bottom row) within both the macro
 * board and every micro board.
 */
public final class UtttBoard {
    public static final int OPEN=0, WON_SEAT1=1, WON_SEAT2=2, DRAW=3;
    private static final int[][] LINES={{0,1,2},{3,4,5},{6,7,8},{0,3,6},{1,4,7},{2,5,8},{0,4,8},{2,4,6}};
    /** microResult: 0 none, 1 won, 2 drawn. forcedBoard: -1 means a free choice of any open board. */
    public record Outcome(int microBoard, int cell, int microResult, int macroWinner, int[] macroLine, boolean completed, int forcedBoard) {}
    private final int[][] cells=new int[9][9];
    private final int[] microStatus=new int[9];
    private final int[] moves=new int[2], microWins=new int[2];
    private int forcedBoard=-1, current, moveCount, macroWinner;
    private int[] macroLine;
    private boolean finished;

    public UtttBoard(int starter) {
        if (starter<1 || starter>2) throw new IllegalArgumentException("Invalid starter");
        current=starter;
    }
    public Outcome move(int player, int microBoard, int cell) {
        if (finished) throw new IllegalStateException("Match is complete");
        if (player!=current) throw new IllegalStateException("It is not your turn");
        if (microBoard<0 || microBoard>8 || cell<0 || cell>8) throw new IllegalArgumentException("Invalid board or cell index");
        if (forcedBoard!=-1 && microBoard!=forcedBoard) throw new IllegalArgumentException("Must play in the highlighted board");
        if (microStatus[microBoard]!=OPEN) throw new IllegalArgumentException("That board is already closed");
        if (cells[microBoard][cell]!=0) throw new IllegalArgumentException("That cell is already taken");
        cells[microBoard][cell]=player; moveCount++; moves[player-1]++;
        int microResult=0, won=winnerOf(cells[microBoard]);
        if (won!=0) { microStatus[microBoard]=won; microResult=1; microWins[player-1]++; }
        else if (isFull(cells[microBoard])) { microStatus[microBoard]=DRAW; microResult=2; }
        int macroW=0; int[] macroL=null;
        if (microResult!=0) {
            var ownership=new int[9];
            for (int i=0;i<9;i++) ownership[i]=microStatus[i]==WON_SEAT1?1:microStatus[i]==WON_SEAT2?2:0;
            macroW=winnerOf(ownership);
            if (macroW!=0) { macroL=lineOf(ownership,macroW); macroWinner=macroW; macroLine=macroL; finished=true; }
            else if (allClosed()) finished=true;
        }
        int next=-1;
        if (!finished) { next=microStatus[cell]==OPEN?cell:-1; current=3-current; }
        forcedBoard=finished?-1:next;
        return new Outcome(microBoard,cell,microResult,macroW,macroL==null?null:macroL.clone(),finished,forcedBoard);
    }
    private static int winnerOf(int[] marks) {
        for (var line:LINES) { int a=marks[line[0]],b=marks[line[1]],c=marks[line[2]]; if (a!=0 && a==b && b==c) return a; }
        return 0;
    }
    private static int[] lineOf(int[] marks, int seat) {
        for (var line:LINES) if (marks[line[0]]==seat && marks[line[1]]==seat && marks[line[2]]==seat) return line.clone();
        return null;
    }
    /** Called when a turn expires without a move. The forced-board constraint is untouched since no cell was played. */
    public void passTurn() { if (finished) throw new IllegalStateException("Match is complete"); current=3-current; }
    private static boolean isFull(int[] marks) { for (int m:marks) if (m==0) return false; return true; }
    private boolean allClosed() { for (int s:microStatus) if (s==OPEN) return false; return true; }
    public int current() { return current; }
    public int moveCount() { return moveCount; }
    public int forcedBoard() { return forcedBoard; }
    public boolean complete() { return finished; }
    public int winner() { if (!finished) throw new IllegalStateException("Match is active"); return macroWinner; }
    public int[] winningLine() { return macroLine==null?null:macroLine.clone(); }
    public int[] moves() { return moves.clone(); }
    public int[] microWins() { return microWins.clone(); }
    public int[][] cells() { return java.util.Arrays.stream(cells).map(int[]::clone).toArray(int[][]::new); }
    public int[] microStatus() { return microStatus.clone(); }
}
