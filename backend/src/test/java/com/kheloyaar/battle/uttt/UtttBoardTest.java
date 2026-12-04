package com.kheloyaar.battle.uttt;

import com.kheloyaar.battle.uttt.engine.UtttBoard;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UtttBoardTest {
    private static final int[][] LINES={{0,1,2},{3,4,5},{6,7,8},{0,3,6},{1,4,7},{2,5,8},{0,4,8},{2,4,6}};

    @Test void initialBoardAllowsFirstMoveAnywhere() {
        var b=new UtttBoard(1);
        assertEquals(1,b.current());assertEquals(-1,b.forcedBoard());assertEquals(0,b.moveCount());
        var outcome=b.move(1,4,4);
        assertEquals(0,outcome.microResult());assertFalse(outcome.completed());assertEquals(2,b.current());
    }
    @Test void cellPositionRoutesOpponentToMatchingBoard() {
        assertEquals(0,new UtttBoard(1).move(1,4,0).forcedBoard());
        assertEquals(4,new UtttBoard(1).move(1,0,4).forcedBoard());
        assertEquals(8,new UtttBoard(1).move(1,2,8).forcedBoard());
    }
    @Test void forcedBoardIsEnforced() {
        var b=new UtttBoard(1);b.move(1,4,0);
        assertThrows(IllegalArgumentException.class,()->b.move(2,1,0));
        b.move(2,0,1);assertEquals(1,b.current());assertEquals(1,b.forcedBoard());
    }
    @Test void invalidMovesAreRejected() {
        assertThrows(IllegalArgumentException.class,()->new UtttBoard(1).move(1,-1,0));
        assertThrows(IllegalArgumentException.class,()->new UtttBoard(1).move(1,0,9));
        assertThrows(IllegalStateException.class,()->new UtttBoard(1).move(2,0,0)); // wrong turn
        var b=new UtttBoard(1);
        b.move(1,4,4); // routes seat 2 to board 4
        b.move(2,4,0); // routes seat 1 to board 0
        assertThrows(IllegalArgumentException.class,()->b.move(1,4,1)); // wrong board: must play the forced board (0)
        b.move(1,0,0); // routes seat 2 back to board 0 (cell 0 just played)
        assertThrows(IllegalArgumentException.class,()->b.move(2,0,0)); // cell already taken
    }
    @Test void occupiedCellsAndClosedBoardsRejectMoves() {
        var b=new UtttBoard(1);
        winMicroBoard(b,1,0,new int[]{0,1,2}); // board 0 won by seat 1
        // Board 0 is now closed; attempting to directly target it must fail, even with a free choice available.
        assertThrows(IllegalArgumentException.class,()->b.move(b.current(),0,4));
    }
    @Test void freeMoveGrantedWhenDestinationAlreadyWon() {
        var b=new UtttBoard(1);
        winMicroBoard(b,1,0,new int[]{0,1,2});
        // It is now seat 2's turn with a free choice; send seat 2 toward board 0 deliberately via a fresh board.
        int park=firstUntouchedBoard(b,Set.of(0));
        var routed=b.move(b.current(),park,0);
        assertEquals(-1,routed.forcedBoard(),"routing into an already-closed board must grant a free choice");
    }
    @Test void allEightMicroWinningLinesForBothSeats() {
        for (var line:LINES) {
            var forSeat1=new UtttBoard(1);
            var outcome1=winMicroBoard(forSeat1,1,0,line);
            assertEquals(1,outcome1.microResult(),"seat 1 should win via "+Arrays.toString(line));
            assertEquals(UtttBoard.WON_SEAT1,forSeat1.microStatus()[0]);

            var forSeat2=new UtttBoard(2);
            var outcome2=winMicroBoard(forSeat2,2,0,line);
            assertEquals(1,outcome2.microResult(),"seat 2 should win via "+Arrays.toString(line));
            assertEquals(UtttBoard.WON_SEAT2,forSeat2.microStatus()[0]);
        }
    }
    @Test void allEightMacroWinningLinesForSeatOne() {
        for (var macroLine:LINES) {
            var b=new UtttBoard(1);
            int boardA=macroLine[0], boardB=macroLine[1], boardC=macroLine[2];
            var patternA=choosePattern(boardA,Set.of(boardB,boardC));
            winMicroBoard(b,1,boardA,patternA);
            // Choose patternB before picking a parking board, then park somewhere patternB's own throwaways will
            // never target, so the two don't collide on the same cell.
            var patternB=choosePattern(boardB,Set.of(boardA,boardC));
            int parkA=firstBoardWithFreeCell(b,withPatternCells(Set.of(boardA,boardB,boardC),boardB,patternB),boardB);
            b.move(2,parkA,boardB); // seat 2's free move after boardA closes; routes seat 1 into boardB
            winMicroBoard(b,1,boardB,patternB);
            var patternC=choosePattern(boardC,Set.of(boardA,boardB));
            int parkB=firstBoardWithFreeCell(b,withPatternCells(Set.of(boardA,boardB,boardC),boardC,patternC),boardC);
            b.move(2,parkB,boardC); // seat 2's free move after boardB closes; routes seat 1 into boardC
            var finalOutcome=winMicroBoard(b,1,boardC,patternC);
            assertTrue(finalOutcome.completed(),"macro line "+Arrays.toString(macroLine)+" should complete the match");
            assertEquals(1,finalOutcome.macroWinner());
            assertArrayEquals(macroLine,b.winningLine());
            assertThrows(IllegalStateException.class,()->b.move(2,0,0),"no further moves after completion");
        }
    }
    private Set<Integer> withPatternCells(Set<Integer> base,int board,int[] pattern) {
        var result=new HashSet<>(base);for (int c:pattern) if (c!=board) result.add(c);return result;
    }
    @Test void randomizedCompleteGamesPreserveAllInvariantsAndIncludeDraws() {
        var random=new Random(7331);int draws=0;
        for (int game=0;game<300;game++) {
            var b=new UtttBoard(1+random.nextInt(2));
            int count=0;
            while (!b.complete()) {
                var legal=legalMoves(b);
                assertFalse(legal.isEmpty(),"a non-complete board must always have a legal move");
                var choice=legal.get(random.nextInt(legal.size()));
                int seat=b.current();
                var outcome=b.move(seat,choice[0],choice[1]);
                count++;
                assertEquals(count,b.moveCount());
                assertTrue(count<=81);
                if (outcome.completed() && outcome.macroWinner()!=0) {
                    var status=b.microStatus();
                    for (int board:b.winningLine()) assertNotEquals(UtttBoard.DRAW,status[board],"a drawn board must never be part of a winning macro line");
                }
            }
            if (b.winner()==0) draws++;
            assertThrows(IllegalStateException.class,()->b.move(b.current(),0,0));
        }
        assertTrue(draws>0,"Random play over many games should sometimes draw");
    }
    /** Enumerates every (board,cell) pair legal for the board's current mover right now. */
    private List<int[]> legalMoves(UtttBoard b) {
        var moves=new ArrayList<int[]>();
        var status=b.microStatus();var cells=b.cells();
        int forced=b.forcedBoard();
        for (int board=0;board<9;board++) {
            if (forced!=-1 && board!=forced) continue;
            if (status[board]!=UtttBoard.OPEN) continue;
            for (int cell=0;cell<9;cell++) if (cells[board][cell]==0) moves.add(new int[]{board,cell});
        }
        return moves;
    }
    /** Wins micro board `board` for `seat` using `line` as the three cells, parking the opponent in fresh boards
     * between moves so they never place a mark inside `board`. Requires it to already be `seat`'s turn with
     * `board` either forced or free. */
    private UtttBoard.Outcome winMicroBoard(UtttBoard b,int seat,int board,int[] line) {
        int opponent=3-seat;
        var cells=new ArrayList<Integer>();for(int c:line)cells.add(c);
        cells.sort(Comparator.comparingInt(c->c==board?1:0)); // defer the self-referential cell (if any) to last
        UtttBoard.Outcome last=null;
        for (int i=0;i<cells.size();i++) {
            int cell=cells.get(i);
            last=b.move(seat,board,cell);
            if (i<cells.size()-1) b.move(opponent,cell,board); // throwaway that routes `seat` straight back to `board`
        }
        return last;
    }
    /** Picks one of the 8 standard lines to win `board` with. Requires the line to contain `board`'s own index
     * (so the deferred, self-referential final move closes the board and grants the next player a free choice,
     * rather than routing them into some other fresh board) and requires every other cell in the line to avoid
     * `protect` (so those boards stay untouched for a later win). */
    private int[] choosePattern(int board,Set<Integer> protect) {
        outer:
        for (var line:LINES) {
            boolean containsBoard=false;for (int c:line) if (c==board) containsBoard=true;
            if (!containsBoard) continue;
            for (int c:line) if (c!=board && protect.contains(c)) continue outer;
            return line;
        }
        throw new IllegalStateException("No safe winning pattern for board "+board+" avoiding "+protect);
    }
    /** A board (not in `excludedBoards`) that is still OPEN and has the given cell free, so it's safe to play
     * there even if it already holds an unrelated mark from an earlier throwaway. */
    private int firstBoardWithFreeCell(UtttBoard b,Set<Integer> excludedBoards,int cell) {
        var status=b.microStatus();var cells=b.cells();
        for (int board=0;board<9;board++) {
            if (excludedBoards.contains(board) || status[board]!=UtttBoard.OPEN || cells[board][cell]!=0) continue;
            return board;
        }
        throw new IllegalStateException("No board with cell "+cell+" free, excluding "+excludedBoards);
    }
    /** A board with every cell still empty, so any cell index is safe to play there without colliding with earlier throwaways. */
    private int firstUntouchedBoard(UtttBoard b,Set<Integer> excluded) {
        var cells=b.cells();
        outer:
        for (int board=0;board<9;board++) {
            if (excluded.contains(board)) continue;
            for (int c:cells[board]) if (c!=0) continue outer;
            return board;
        }
        throw new IllegalStateException("No untouched board available");
    }
}
