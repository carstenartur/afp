package io.github.carstenartur.afp.model;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OrthogonalAxesTest {
    @Test void allEightOrthogonalCombinationsStayInsideObject() {
        int count=0;
        for (int i=0;i<4;i++) for (int b=0;b<4;b++) {
            if ((i+b)%2==0) continue;
            var t=OrthogonalAxes.fromCorner(i*5400,b*5400,100,200);
            double inline=i%2==0?100:200;
            double baseline=b%2==0?100:200;
            for (double x:new double[]{0,inline}) for(double y:new double[]{0,baseline}) {
                var p=t.apply(x,y);
                assertTrue(p.x()>=0 && p.x()<=100);
                assertTrue(p.y()>=0 && p.y()<=200);
            }
            assertEquals(1.0,Math.abs(t.a()*t.d()-t.b()*t.c()));
            count++;
        }
        assertEquals(8,count);
    }
    @Test void rejectsParallelAndNonOrthogonalAxes() {
        assertThrows(IllegalArgumentException.class,()->OrthogonalAxes.fromCorner(0,10800,100,200));
        assertThrows(IllegalArgumentException.class,()->OrthogonalAxes.fromCorner(1,5400,100,200));
    }
}
