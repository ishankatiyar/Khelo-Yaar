package com.kheloyaar.battle.dots;

import com.kheloyaar.battle.dots.engine.Board;
import java.util.*;
import org.junit.jupiter.api.Test;
import static com.kheloyaar.battle.dots.engine.Board.Orientation.*;
import static org.junit.jupiter.api.Assertions.*;

class BoardTest {
    @Test void rectangularInitializationAndDefensiveSnapshots() {
        var b=new Board(4,6,2);assertEquals(15,b.totalBoxes());assertEquals(4,b.horizontal().length);assertEquals(5,b.horizontal()[0].length);
        assertEquals(3,b.vertical().length);assertEquals(6,b.vertical()[0].length);assertEquals(2,b.current());
        b.horizontal()[0][0]=2;assertEquals(0,b.horizontal()[0][0]);
    }
    @Test void singleBoxRetainsTurnAndTwoBoxesCompleteTogether() {
        var b=new Board(2,3,1);
        for(int r=0;r<2;r++)for(int c=0;c<2;c++)assertEquals(0,b.move(b.current(),HORIZONTAL,r,c).boxes().size());
        b.move(b.current(),VERTICAL,0,0);
        var one=b.move(b.current(),VERTICAL,0,1);assertEquals(1,one.boxes().size());assertTrue(one.extraTurn());assertEquals(one.player(),b.current());
        var last=b.move(b.current(),VERTICAL,0,2);assertTrue(last.completed());assertEquals(2,b.scores()[one.player()-1]);assertEquals(one.player(),b.winner());
        assertThrows(IllegalStateException.class,()->b.move(b.current(),VERTICAL,0,2));
        var two=new Board(2,3,1);
        for(int r=0;r<2;r++)for(int c=0;c<2;c++)two.move(two.current(),HORIZONTAL,r,c);
        two.move(two.current(),VERTICAL,0,0);two.move(two.current(),VERTICAL,0,2);
        var doubleBox=two.move(two.current(),VERTICAL,0,1);assertEquals(2,doubleBox.boxes().size());assertEquals(1,two.doubles()[doubleBox.player()-1]);assertEquals(2,two.bestStreaks()[doubleBox.player()-1]);
    }
    @Test void verticalSharedBoundaryAlsoCompletesTwoBoxes() {
        var b=new Board(3,2,1);
        for(int r=0;r<2;r++)for(int c=0;c<2;c++)b.move(b.current(),VERTICAL,r,c);
        b.move(b.current(),HORIZONTAL,0,0);b.move(b.current(),HORIZONTAL,2,0);
        assertEquals(2,b.move(b.current(),HORIZONTAL,1,0).boxes().size());
    }
    @Test void invalidMovesNeverMutateBoard() {
        var b=new Board(4,4,1);
        assertThrows(IllegalStateException.class,()->b.move(2,HORIZONTAL,0,0));
        assertThrows(IllegalArgumentException.class,()->b.move(1,HORIZONTAL,-1,0));
        assertThrows(IllegalArgumentException.class,()->b.move(1,HORIZONTAL,0,3));
        assertThrows(IllegalArgumentException.class,()->b.move(1,VERTICAL,3,0));
        assertThrows(IllegalArgumentException.class,()->b.move(1,null,0,0));
        assertEquals(0,b.moveCount());b.move(1,HORIZONTAL,0,0);assertEquals(2,b.current());
        assertThrows(IllegalArgumentException.class,()->b.move(2,HORIZONTAL,0,0));assertEquals(1,b.moveCount());
    }
    @Test void randomizedCompleteGamesPreserveAllInvariantsAndIncludeDraws() {
        var random=new Random(4829);int draws=0;
        for(int game=0;game<200;game++){
            int rows=2+random.nextInt(7),cols=2+random.nextInt(7);var b=new Board(rows,cols,1+random.nextInt(2));
            var edges=new ArrayList<int[]>();for(int r=0;r<rows;r++)for(int c=0;c<cols-1;c++)edges.add(new int[]{0,r,c});
            for(int r=0;r<rows-1;r++)for(int c=0;c<cols;c++)edges.add(new int[]{1,r,c});Collections.shuffle(edges,random);
            int count=0;for(var e:edges){int player=b.current();var outcome=b.move(player,e[0]==0?HORIZONTAL:VERTICAL,e[1],e[2]);count++;
                assertTrue(outcome.boxes().size()<=2);assertEquals(count,b.moveCount());
                int claimed=(int)Arrays.stream(b.owners()).flatMapToInt(Arrays::stream).filter(n->n!=0).count();
                assertEquals(claimed,Arrays.stream(b.scores()).sum());assertTrue(claimed<=b.totalBoxes());
                if(!b.complete())assertEquals(outcome.boxes().isEmpty()?3-player:player,b.current());
            }
            assertTrue(b.complete());assertEquals(b.totalBoxes(),b.claimed());if(b.winner()==0)draws++;
        }
        assertTrue(draws>0,"Rectangular boards with an even box count can draw");
    }
}
