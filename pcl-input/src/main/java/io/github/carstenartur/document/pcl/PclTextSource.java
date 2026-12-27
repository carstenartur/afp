package io.github.carstenartur.document.pcl;

import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.structure.Structure;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Restricted PCL text stream. Letter, 10 cpi, 6 lpi, 1/4 inch margins.
 * Form feed preserves the column. Reset is supported only at page boundaries. */
public record PclTextSource(String stream) implements DocumentJob.Source {
    public PclTextSource {
        if(stream.length()>4_000_000)throw new IllegalArgumentException("Text input limit");
    }

    private record Run(String text,int column,int line){}
    private record Sheet(List<Run> runs) implements Page {
        @Override public double width(){ return 612; }
        @Override public double height(){ return 792; }
        @Override public Structure structure(){
            var text=new StringBuilder();
            int line=0, column=0;
            for(var run:runs){
                if(run.line()!=line){
                    text.append("\n".repeat(run.line()-line));
                    column=0;
                    line=run.line();
                }
                if(run.column()<column)return Structure.NONE;
                text.append(" ".repeat(run.column()-column)).append(run.text());
                column=run.column()+run.text().length();
            }
            return text.isEmpty()?Structure.NONE:Structure.mapped(List.of(text.toString()));
        }
        @Override public void replay(Canvas canvas)throws IOException {
            for(var run:runs)canvas.text("Courier",run.text(),10,18+7.2*run.column(),28+12*run.line(),0xff000000);
        }
    }

    @Override public void emit(Page.Sink receiver)throws IOException {
        var runs=new ArrayList<Run>();
        int line=0,column=0;
        for(int i=0;i<stream.length();){
            char c=stream.charAt(i++);
            switch(c){
                case '\r' -> column=0;
                case '\n' -> line++;
                case '\f' -> {
                    receiver.accept(new Sheet(List.copyOf(runs)));
                    runs.clear();
                    line=0;
                }
                case 27 -> {
                    if(i>=stream.length() || stream.charAt(i++)!='E' || !runs.isEmpty())
                        throw new IOException("Unsupported PCL command or mid-page reset");
                    column=line=0;
                }
                default -> {
                    int start=i-1;
                    if(c<32 || c>126)throw new IOException("Unsupported PCL character");
                    while(i<stream.length() && stream.charAt(i)>=32 && stream.charAt(i)<=126)i++;
                    int length=i-start;
                    if(line>=63 || column+length>80 || runs.size()>=5040)
                        throw new IOException("Text outside PCL profile");
                    runs.add(new Run(stream.substring(start,i),column,line));
                    column+=length;
                }
            }
        }
        if(!runs.isEmpty())receiver.accept(new Sheet(List.copyOf(runs)));
    }
}
