package io.hyperfoil.tools.qdup.stream;

import io.hyperfoil.tools.yaup.Sets;
import org.jboss.logging.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * need to return length of full match or length or partial match
 * just return length of match and then check if last char is m
 */
public class EscapeFilteredStream extends MultiStream {
    private final static Logger logger = Logger.getLogger(MethodHandles.lookup().lookupClass());

    private static final int BS = 8; //backspace
    private static final int CR = 13;  //\u000d
    private static final int ESC = 27; //\u001b
    private static final int NULL = 0; //\u0000
    private static final int SHIFT_IN = 15;
    private static final int SHIFT_OUT = 14;
    public static final byte[] OSC_3008_PREFIX = new byte[]{ESC,']','3','0','0','8'};
    public static final byte[] OSC_3008_SUFFIX = new byte[]{ESC,'\\'};
    public static final byte[] OSC_2_PREFIX = new byte[]{ESC,']','2',';'};
    public static final byte[] OSC_2_SUFFIX = new byte[]{7};
    public static final byte[] OSC_1_PREFIX = new byte[]{ESC,']','1',';'};
    public static final byte[] OSC_1_SUFFIX = new byte[]{7};

    //https://en.wikipedia.org/wiki/ANSI_escape_code
    private static final Set<Character> CONTROL_SUFFIX = Sets.of(
            'A',//cursor up
            'B',//cursor down
            'C',//cursor forward
            'D',//cursor back
            'E',//cursor next line
            'F',//cursor previous line
            'G',//cursor horizontal absolute
            'H',//cursor position
            'J',//erase display
            'K',//erase in line
            'S',//scroll up
            'T',//scroll down
            'f',//horozontal,vertical position
            'm',//graphical rendering
            'i',//aux port on
            'n',//device status
            's',//save cursor position
            'u', //restore cursor position
            'h',//seen in git output, switches screen?
            'l',//same as 'h', seen in git and supposedly changes screens?
            (char)7, //BEL
            (char)156 //ST
            );
    private static final org.slf4j.Logger log = LoggerFactory.getLogger(EscapeFilteredStream.class);

    private byte[] buffered;
    private int writeIndex = 0;
    private boolean osc3008 = false;
    private boolean osc2 = false;
    private boolean osc1 = false;

    public EscapeFilteredStream(){this("");}
    public EscapeFilteredStream(String name){
        super(name);
        buffered = new byte[20*1024];
    }
    protected void superWrite(byte b[], int off, int len) throws IOException {
        if(len < 0 || b.length - off < len){
            logger.error("superWrite invalid write(b.length="+b.length+", off="+off+", length=" + len+")\n"
                    +MultiStream.printByteCharacters(b,off,b.length-off)+"\n"+
                    Arrays.asList(Thread.currentThread().getStackTrace()).stream().map(ste->ste.getClassName()+"."+ste.getMethodName()+"():"+ste.getLineNumber()).collect(Collectors.joining("\n")));
        }
        super.write(b,off,len);
    }

    public void flushBuffer() throws IOException {
        if(writeIndex>0){
            superWrite(buffered,0,writeIndex);
            writeIndex=0;
        }
    }

    public String getBuffered(){
        return new String(buffered,0,writeIndex);
    }

    @Override
    public void flush()throws IOException {
        //flushBuffer();
    }

    @Override
    public void close()throws IOException {
        flushBuffer();
        //why do we not call super.close()
    }

    public void reset(){
        writeIndex = 0;
    }

    @Override
    public void write(byte b[]) throws IOException {
        write(b,0,b.length);
    }

    // returns the index after the last byte written to destination
    public static int copyNonNulBytes(byte[] source, int sourceOffset, byte[] destination, int destinationOffset, int len){
        int nonNullIndex = -1;
        int lastWriteIndex = destinationOffset;
        for(int i=sourceOffset;i<sourceOffset+len;i++){
            if (source[i] == 0) {
                if(nonNullIndex > -1){ // flush to this point
                    int writeLength = i-nonNullIndex;
                    System.arraycopy(source,nonNullIndex,destination,lastWriteIndex,writeLength);
                    nonNullIndex = -1;
                    lastWriteIndex += writeLength;
                }
            }else{
                if(nonNullIndex == -1){
                    nonNullIndex = i;
                }
            }
        }
        if(nonNullIndex > -1){
            int writeLength = len- (nonNullIndex-sourceOffset);
            System.arraycopy(source,nonNullIndex,destination,lastWriteIndex,writeLength);
            lastWriteIndex += writeLength;
        }
        return lastWriteIndex;
    }

    @Override
    public void write(byte b[], int off, int len) throws IOException {
        try {
            int flushIndex = 0;
            int trailingEscapeIndex = Integer.MAX_VALUE;
            //expand the buffer if needed
            if (writeIndex + len > buffered.length) {
                int needed = writeIndex + len - buffered.length;
                byte[] newBuffer = new byte[buffered.length + needed];
                System.arraycopy(buffered, 0, newBuffer, 0, writeIndex);
                buffered = newBuffer;
            }
            //System.arraycopy(b, off, buffered, writeIndex, len);
            //writeIndex += len;
            int newWriteIndex = copyNonNulBytes(b,off,buffered,writeIndex,len);
            writeIndex = newWriteIndex;

            for (int currentIndex = flushIndex; currentIndex < writeIndex; currentIndex++) {
                boolean filtered = false;
                do {
                    filtered = false;
                    int escapeLength = escapeLength(buffered, currentIndex, writeIndex - currentIndex);
                    if (escapeLength > 0 && isCompleteEscapeSequence(buffered, currentIndex, escapeLength)) {//is full match, flush to super
                        filtered = true;

                    } else if (escapeLength > 0) {//match reached end of buffer
                        if (trailingEscapeIndex > currentIndex) {
                            trailingEscapeIndex = currentIndex;
                        }
                    }
                    if (filtered) {
                        //broken escape sequences are not supported in terminals
                        //is this true? Don't see that in spec
                        if (flushIndex < currentIndex) {
                            superWrite(buffered, flushIndex, currentIndex - flushIndex);
                        }
                        currentIndex += escapeLength;
                        flushIndex = currentIndex;
                        trailingEscapeIndex = Integer.MAX_VALUE;
                    }
                } while (filtered);
            }
            if (trailingEscapeIndex < Integer.MAX_VALUE) {//flush from flushIndex to trailingPrefixIndex
                if (trailingEscapeIndex - flushIndex > 0) {
                    superWrite(buffered, flushIndex, trailingEscapeIndex - flushIndex);
                }
                flushIndex = trailingEscapeIndex;

            } else {// no matches and no potential matches, flush everything
                superWrite(buffered, flushIndex, writeIndex - flushIndex);
                flushIndex = writeIndex - 1;
                flushIndex = writeIndex;//TODO testing if fixes double write


            }
            //compact the buffer
            if (flushIndex > 0) {
                System.arraycopy(buffered, flushIndex, buffered, 0, writeIndex - flushIndex);
                writeIndex = writeIndex - flushIndex;
                if(isOsc3008Start(buffered,0,writeIndex)){
                    osc3008 = true;
                }else{
                    osc3008 = false;
                }
                if(isOsc2Start(buffered,0,writeIndex)){
                    osc2 = true;

                }else{
                    osc2 = false;
                }
                if(isOsc1Start(buffered,0,writeIndex)){
                    osc1 = true;
                }else {
                    osc1 = false;
                }
            }

        }catch(Exception e){
            logger.error(e.getMessage(),e);
            throw new RuntimeException("b.length="+(b==null?"null":b.length)+" off="+off+" len="+len+" buffered.length="+buffered.length, e);
        }
    }
    //basically just makes sure we have \u001b[...m
    //checks that the escape sequence is complete and not partially finished
    public boolean isOsc3008Start(byte b[], int off, int len){
        return len>=6 &&
                b[ off + 0 ]==OSC_3008_PREFIX[0] &&
                b[ off + 1 ]==OSC_3008_PREFIX[1] &&
                b[ off + 2 ]==OSC_3008_PREFIX[2] &&
                b[ off + 3 ]==OSC_3008_PREFIX[3] &&
                b[ off + 4 ]==OSC_3008_PREFIX[4] &&
                b[ off + 5 ]==OSC_3008_PREFIX[5];
    }
    public boolean isOsc3008Full(byte b[], int off, int len){
        return isOsc3008Start(b,off,len) &&
                b[off+ len -2] == OSC_3008_SUFFIX[0] &&
                b[off+ len -1] == OSC_3008_SUFFIX[1];
    }
    public boolean isOsc2Start(byte b[],int off, int len){
        return len >= OSC_2_PREFIX.length &&
                b[off ] == OSC_2_PREFIX[0] &&
                b[off+1] == OSC_2_PREFIX[1] &&
                b[off+2] == OSC_2_PREFIX[2] &&
                b[off+3] == OSC_2_PREFIX[3];
    }
    public boolean isOsc2Full(byte b[], int off, int len){
        return isOsc2Start(b,off,len) &&
                b[off+len-1] == OSC_2_SUFFIX[0];
    }
    public boolean isOsc1Start(byte b[],int off, int len){
        return len>= OSC_1_PREFIX.length &&
                b[off] == OSC_1_PREFIX[0] &&
                b[off+1] == OSC_1_PREFIX[1] &&
                b[off+2] == OSC_1_PREFIX[2] &&
                b[off+3] == OSC_1_PREFIX[3];
    }
    public boolean isOsc1Full(byte b[],int off, int len){
        return isOsc1Start(b,off,len) &&
                b[off+len-1] == OSC_1_SUFFIX[0];
    }
    public int matchLength(byte b[],int off,int len,byte tomatch[]){
        int i=0;
        while(off+i < b.length && i < len && i < tomatch.length && b[off+i] == tomatch[i]){
            i++;
        }
        return i;
    }
    public boolean isCompleteEscapeSequence(byte b[], int off, int len){
        boolean rtrn =
                (len ==1 && (b[off] == CR || b[off] == SHIFT_IN || b[off] == SHIFT_OUT))
                ||
                (
                  len >= 2 && b[off]=='#' && b[off+1] == ESC && isCompleteEscapeSequence(b,off+1,len-1)
                ) || (
                    len >= 2 && (b[off]=='e' || b[off]=='w') && b[off+1]==8    //miss-configured backspace in zsh
                ) ||
                (
                    b[off]==ESC
                    &&
                    (
                        (
                            ( len>=3 && b[off+1]=='[' && CONTROL_SUFFIX.contains((char)b[off+len-1]))
                            || (len == 2 && b[off+1]=='=')
                            || (len == 2 && b[off+1]=='>')
                        ) || (
                            len>=15
                            && b[off+ 1]==']'
                            && b[off+ 2]=='7'
                            && b[off+ 3]=='7'
                            && b[off+ 4]=='7'
                            && b[off+ 5]==';'
                            && b[off+ 6]=='p'
                            && b[off+ 7]=='r'
                            && b[off+ 8]=='e'
                            && b[off+ 9]=='e'
                            && b[off+10]=='x'
                            && b[off+11]=='e'
                            && b[off+12]=='c'
                            && b[off+13]==ESC
                            && b[off+14]=='\\'
                        ) || ( // osc 3008 start of message and end of message
                          isOsc3008Full(b,off,len) ||
                          isOsc1Full(b,off,len) ||
                          isOsc2Full(b,off,len)
                        ) || (
                          len >= 2 && b[off+ 1]=='\\' // osc 3008 end of message
                        )
                    )
                );
        if(!rtrn && len >=5 && b[off]==ESC && b[off+1]==']' && b[off+2]=='0' && b[off+3]==';'){
            int i=0;
            while(off + i < len && b[off + i] != (char)7){
                i++;
            }
            rtrn = off + i < len && b[off + i] == (char) 7;
        }
        return rtrn;
    }
    //return length of match up to len or 0 if match failed
    public int escapeLength(byte b[], int off, int len) {
        boolean matching = true;
        int rtrn = 0;
        if(osc1){
            int i=0;
            while(rtrn + i < len && b[off + rtrn + i] != OSC_1_SUFFIX[0]){
                i++;
            }
            rtrn += i;
        }else if (osc2){
            int i=0;
            while(rtrn + i < len && b[off + rtrn + i] != OSC_2_SUFFIX[0]){
                i++;
            }
            rtrn += i;
        }else if(osc3008){
            //look for ESC\
            int i=0;
            while(rtrn + i < len && b[off + rtrn + i] != ESC){
                i++;
            }
            if(rtrn + i +1 < len && b[off + rtrn + i +1 ] == '\\'){
                i++;
            }
            rtrn = i;
        }else if (b[off] == 'e' || b[off] == 'w'){ // check for miss-configured zsh backspace
            if(len == 1 ){
                rtrn = 1;
            }else if(len >= 2 && b[off+1] == BS){
                rtrn = 2;
            }
        }else if( len >= 2 && b[off] == '#' && b[off+1] == ESC){ //zsh
            rtrn = 1+escapeLength(b,off+1,len-1);
        }else if( b[off]==ESC ) {//\003
            rtrn = 1;
            if (2 <= len) {
                if (b[off + 1] == '[') {
                    rtrn = 2;//the initial 2 matched characters
                    if (rtrn < len && b[off + rtrn] == '?') {
                        rtrn = 3;// ^[[? indicates the sequence is for private use
                    }
                    while (matching && rtrn < len) {
                        while (rtrn < len && b[off + rtrn] >= '0' && b[off + rtrn] <= '9') {//digit
                            rtrn++;
                        }
                        //not an integer, if ; continue
                        if (rtrn < len) {
                            if (b[off + rtrn] == ';') {
                                rtrn++;
                            } else if (CONTROL_SUFFIX.contains((char) b[off + rtrn])) {
                                rtrn++;//we matched this character too
                                matching = false;//end of match
                            } else {//false alarm, not a valid escape character
                                rtrn = 0;//why do we reset to 0? I don't remember...
                                matching = false;
                            }
                        } else {
                            matching = false;//stop the match at end of len
                        }
                    }
                } else if (b[off + 1] == ']') {
                    rtrn = 2;
                    int i=0;
                    //VTE preexec
                    byte tofind[] = new byte[]{'7','7','7',';','p','r','e','e','x','e','c',ESC,'\\'};
                    while(rtrn+i < len && i < tofind.length && matching ) {
                        matching = tofind[i]==b[off+rtrn+i];
                        if(matching) {
                            i++;
                        }else{
                            i=0;
                            rtrn=0;
                        }
                    }
                    rtrn += i;
                    if(i == 0){//did not match VTE
                        if(len > 2 && b[off + 2] == '0'){
                            rtrn = 2;
                        }
                        if(rtrn == 2 && len > 3 && b[off + 3] == ';'){
                            while(rtrn+i < len && b[off+rtrn+i] != (char)7){
                                i++;
                            }
                            rtrn = rtrn + i;
                            if(off+rtrn < len && b[off+rtrn] == (char)7){
                                rtrn++;
                            }
                        }else {
                            int osc1MatchLength = matchLength(b,off,len,OSC_1_PREFIX);
                            int osc2MatchLength = matchLength(b,off,len,OSC_2_PREFIX);
                            if( osc1MatchLength == OSC_1_PREFIX.length) {

                                i = 0;
                                while (i + osc1MatchLength < len && b[off + osc1MatchLength + i] != OSC_1_SUFFIX[0]) {
                                    i++;
                                }
                                if(off + osc1MatchLength + i < b.length && b[off + osc1MatchLength + i] == OSC_1_SUFFIX[0]){
                                    i++;
                                }
                                osc1MatchLength += i;
                                rtrn = osc1MatchLength;
                            }else if (osc2MatchLength == OSC_2_PREFIX.length) {
                                i = 0;
                                while (i + osc2MatchLength < len && b[off + osc2MatchLength + i] != OSC_2_SUFFIX[0]) {
                                    i++;
                                }
                                if(off + osc2MatchLength + i < b.length && b[off + osc2MatchLength + i] == OSC_2_SUFFIX[0]){
                                    i++;
                                }
                                osc2MatchLength += i;
                                rtrn = osc2MatchLength;
                            }else if (Math.max(osc1MatchLength,osc2MatchLength) > 2){
                                rtrn = Math.max(osc1MatchLength,osc2MatchLength);
                            }else{
                                matching = true;
                                while (rtrn + i < len && i < OSC_3008_PREFIX.length && matching) {
                                    matching = OSC_3008_PREFIX[i] == b[off + rtrn + i];
                                    i++;
                                }
                                if (i == OSC_3008_PREFIX.length && matching) {//if fully matching the osc 3008 prefix
                                    //osc3008 = true; //TODO set osc3008 somewhere else?
                                    while (rtrn + i < len && matching) {//scan for ESC\
                                        if (b[off + rtrn + i] == OSC_3008_SUFFIX[0]) {
                                            if (rtrn + i + 1 < len && b[off + rtrn + i + 1] == OSC_3008_SUFFIX[1]) {
                                                i++;
                                                matching = false;//end of prefix sequence
                                            }
                                        }
                                        i++;//test the next character
                                    }
                                }
                                rtrn += i; //increment i to wherever osc 3008 ended or mid osc 3008
                            }
                        }
                    }

                } else if (b[off + 1] == '=') {
                    rtrn = 2; //^[= is from DEC VT100s application mode
                } else if (b[off + 1] == '>') {
                    rtrn = 2;
                } else {
                    rtrn = 0;
                }
            }
        }else if (b[off] == SHIFT_IN || b[off] == SHIFT_OUT){
            rtrn = 1;
        }/*else if ( b[off] == CR ){ //doing this breaks things
            rtrn = 1;
        }*/else{
            rtrn = 0;
        }
        return rtrn;
    }
}
