package com.kheloyaar.battle.dots.engine;

import java.util.ArrayList;
import java.util.List;

/** Pure Java rules. Owner 0 = unclaimed; seats 1 and 2 are permanent for a match. */
public final class Board {
    public enum Orientation { HORIZONTAL, VERTICAL }
    public record Box(int row, int column) {}
    public record Outcome(int player, List<Box> boxes, boolean extraTurn, boolean completed) {}
    private final int rows, columns;
    private final int[][] horizontal, vertical, owners;
    private final int[] scores=new int[2], moves=new int[2], doubles=new int[2], streaks=new int[2], best=new int[2];
    private int current, moveCount, claimed;

    public Board(int rows, int columns, int starter) {
        if (rows<2 || columns<2 || rows>12 || columns>12 || starter<1 || starter>2) throw new IllegalArgumentException("Invalid board dimensions or starter");
        this.rows=rows; this.columns=columns; current=starter;
        horizontal=new int[rows][columns-1]; vertical=new int[rows-1][columns]; owners=new int[rows-1][columns-1];
    }
    public Outcome move(int player, Orientation orientation, int row, int column) {
        if (complete()) throw new IllegalStateException("Match is complete");
        if (player!=current) throw new IllegalStateException("It is not your turn");
        if (orientation==null || row<0 || column<0) throw new IllegalArgumentException("Invalid edge");
        int[][] edges=orientation==Orientation.HORIZONTAL?horizontal:vertical;
        if (row>=edges.length || column>=edges[0].length) throw new IllegalArgumentException("Edge outside board");
        if (edges[row][column]!=0) throw new IllegalArgumentException("Edge is already claimed");
        edges[row][column]=player; moveCount++; moves[player-1]++;
        var boxes=new ArrayList<Box>(2);
        if (orientation==Orientation.HORIZONTAL) { claim(row-1,column,player,boxes); claim(row,column,player,boxes); }
        else { claim(row,column-1,player,boxes); claim(row,column,player,boxes); }
        scores[player-1]+=boxes.size(); claimed+=boxes.size();
        if (boxes.size()==2) doubles[player-1]++;
        if (!boxes.isEmpty()) { streaks[player-1]+=boxes.size(); best[player-1]=Math.max(best[player-1],streaks[player-1]); }
        else passTurn();
        return new Outcome(player,List.copyOf(boxes),!boxes.isEmpty() && !complete(),complete());
    }
    private void claim(int row,int col,int player,List<Box> boxes) {
        if (row<0 || col<0 || row>=rows-1 || col>=columns-1 || owners[row][col]!=0) return;
        if (horizontal[row][col]!=0 && horizontal[row+1][col]!=0 && vertical[row][col]!=0 && vertical[row][col+1]!=0) {
            owners[row][col]=player; boxes.add(new Box(row,col));
        }
    }
    public void passTurn() { if (complete()) throw new IllegalStateException("Match is complete"); streaks[current-1]=0; current=3-current; }
    public int current() { return current; }
    public int rows() { return rows; }
    public int columns() { return columns; }
    public int moveCount() { return moveCount; }
    public int totalBoxes() { return (rows-1)*(columns-1); }
    public int claimed() { return claimed; }
    public boolean complete() { return claimed==totalBoxes(); }
    public int winner() { if (!complete()) throw new IllegalStateException("Match is active"); return scores[0]==scores[1]?0:scores[0]>scores[1]?1:2; }
    public int[] scores() { return scores.clone(); }
    public int[] moves() { return moves.clone(); }
    public int[] doubles() { return doubles.clone(); }
    public int[] bestStreaks() { return best.clone(); }
    public int[][] horizontal() { return copy(horizontal); }
    public int[][] vertical() { return copy(vertical); }
    public int[][] owners() { return copy(owners); }
    private static int[][] copy(int[][] values) { return java.util.Arrays.stream(values).map(int[]::clone).toArray(int[][]::new); }
}
