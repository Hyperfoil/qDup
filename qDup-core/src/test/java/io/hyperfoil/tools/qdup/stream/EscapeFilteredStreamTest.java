package io.hyperfoil.tools.qdup.stream;

import org.junit.Ignore;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.Assert.*;

public class EscapeFilteredStreamTest {


    private String filterPerCharacter(String input,boolean close){
        EscapeFilteredStream fs = new EscapeFilteredStream();
        ByteArrayOutputStream bao = new ByteArrayOutputStream();
        fs.addStream("bao",bao);

        try {
            for(int i=0; i<input.getBytes().length; i++) {
                fs.write(input.getBytes(), i, 1);
            }
            if(close) {
                fs.close();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
        return new String(bao.toByteArray());
    }
    private String filter(String input){
        return filter(input,false);
    }
    private String filter(String input,boolean close){
        EscapeFilteredStream fs = new EscapeFilteredStream();
        ByteArrayOutputStream bao = new ByteArrayOutputStream();
        fs.addStream("bao",bao);

        try {
            fs.write(input.getBytes(),0,input.getBytes().length);
            if(close) {
                fs.close();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }

        return new String(bao.toByteArray());
    }

    @Test
    public void single_character_write(){
        String input = "test input";
        String output = filterPerCharacter(input,true);
        assertEquals(input,output);
    }

    @Test
    public void single_char_length(){
        String input = "\u001b";
        EscapeFilteredStream fs = new EscapeFilteredStream();

        try{
            int length = fs.escapeLength(input.getBytes(),0,input.getBytes().length);

            assertEquals("length should match ",1,length);
        }catch(Exception e){
            fail("Exception trying to get length of single char:"+e.getMessage());
        }
    }

    @Test
    public void copyNonNulBytes_no_nul(){
        byte[] source = new byte[]{1,2,3,4};
        byte[] dest = new byte[]{0,0,0,0};

        int rtrn = EscapeFilteredStream.copyNonNulBytes(source,0,dest,0,4);
        assertEquals(4,rtrn);
        assertArrayEquals(new byte[]{1,2,3,4},dest);
    }
    @Test
    public void copyNonNulBytes_all_nul(){
        byte[] source = new byte[]{0,0,0,0};
        byte[] dest = new byte[]{1,1,1,1};

        int rtrn = EscapeFilteredStream.copyNonNulBytes(source,0,dest,0,4);
        assertEquals(0,rtrn);
        assertArrayEquals(new byte[]{1,1,1,1},dest);
    }

    @Test
    public void copyNonNulBytes_skip_leading_nul(){
        byte[] source = new byte[]{0,0,2,2};
        byte[] dest = new byte[]{1,1,1,1};

        int rtrn = EscapeFilteredStream.copyNonNulBytes(source,0,dest,0,4);
        assertEquals(2,rtrn);
        assertArrayEquals(new byte[]{2,2,1,1},dest);
    }
    @Test
    public void copyNonNulBytes_skip_trailing_nul(){
        byte[] source = new byte[]{0,0,2,2};
        byte[] dest = new byte[]{1,1,1,1};

        int rtrn = EscapeFilteredStream.copyNonNulBytes(source,0,dest,0,4);
        assertEquals(2,rtrn);
        assertArrayEquals(new byte[]{2,2,1,1},dest);
    }
    @Test
    public void copyNonNulBytes_skip_middle_nul(){
        byte[] source = new byte[]{2,0,0,2};
        byte[] dest = new byte[]{1,1,1,1};

        int rtrn = EscapeFilteredStream.copyNonNulBytes(source,0,dest,0,4);
        assertEquals(2,rtrn);
        assertArrayEquals(new byte[]{2,2,1,1},dest);
    }

    @Test
    public void copyNonNulBytes_destination_offset(){
        byte[] source = new byte[]{2,0,0,2};
        byte[] dest = new byte[]{1,1,1,1};

        int rtrn = EscapeFilteredStream.copyNonNulBytes(source,0,dest,2,4);
        assertEquals(4,rtrn);
        assertArrayEquals(new byte[]{1,1,2,2},dest);
    }
    @Test
    public void copyNonNulBytes_source_offset(){
        byte[] source = new byte[]{2,0,0,2};
        byte[] dest = new byte[]{1,1,1,1};

        int rtrn = EscapeFilteredStream.copyNonNulBytes(source,2,dest,2,2);
        assertEquals(3,rtrn);
        assertArrayEquals(new byte[]{1,1,2,1},dest);
    }




    @Test
    public void issue_remove_shift_in(){
        String output = filterPerCharacter(Character.toString(15)+"o"+Character.toString(15)+"ne"+Character.toString(15),true);
        assertEquals("leading, trailing, and injected shift in should be removed", "one",output);
    }
    @Test
    public void issue_remove_shift_out(){
        String output = filterPerCharacter(Character.toString(14)+"o"+Character.toString(14)+"ne"+Character.toString(14),true);
        assertEquals("leading, trailing, and injected shift in should be removed", "one",output);
    }

    @Test
    public void issue31_duplicate_buffer(){
        //was seeing [[[[INFOOO]   - insead of [INFO] - because of escape sequences being split across buffer writes and flushes
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        EscapeFilteredStream stream = new EscapeFilteredStream();
        stream.addStream("baos",outputStream);

        try {
            //[[[[INFOOO]   -
            stream.write(new byte[]{91,27,91,49});//[\u001b1;
            stream.write(new byte[]{59});//;
            stream.write(new byte[]{51});
            stream.write(new byte[]{52,109});
            stream.write(new byte[]{73,78});
            stream.write(new byte[]{70});
            stream.write(new byte[]{79,27});
            stream.write(new byte[]{91});
            stream.write(new byte[]{109});
            stream.write(new byte[]{93});
            stream.write(new byte[]{32,27});
            stream.write(new byte[]{91,49});
            stream.write(new byte[]{109});
            stream.write(new byte[]{45});
        } catch (IOException e) {
            fail("exception writing to stream:"+e.getMessage());
            e.printStackTrace();
        }

        String output = new String(outputStream.toByteArray());
        assertEquals("control characters should be removed: ","[INFO] -",output);


    }

    @Test
    public void near_miss_mid(){
        String input = "  \u001b[bar";
        EscapeFilteredStream fs = new EscapeFilteredStream();
        ByteArrayOutputStream bao = new ByteArrayOutputStream();
        fs.addStream("bao",bao);

        try {
            fs.write(input.getBytes(),0,input.getBytes().length);
        } catch (IOException e) {
            e.printStackTrace();
        }

        String response = new String(bao.toByteArray());

        assertEquals("expect to remove the escape:","  \u001b[bar",filter(input));

    }

    @Test
    public void filter_null(){
        String input = " \0\0\0\0 ";
        assertEquals("expect to remove null","  ",filter(input));
    }

    @Test
    public void filter_zsh_hash_escape(){
        String input = "\0\0#\u001b[m\0\0foo\0\0#\u001b[m\0";
        String output = filter(input);
        assertEquals("expect to remove the escape:","foo",output);
    }

    @Test
    public void filter_zsh_echo_ran(){
        // \e]2;echo "ran"\e]1;echoran\r\n\e[1m\e[7m#\e[27m\e[1m\e[0m
        String input = new String(new byte[]{ 27, 93, 50, 59,101, 99,104,111, 32, 34,114, 97,110, 34,  7,  27, 93, 49, 59,101, 99,104,111,  7,114, 97,110,  13,  10,  27, 91, 49,109,  27, 91, 55,109, 35,  27, 91, 50, 55,109,  27, 91, 49,109,  27, 91, 48,109, 32, 32});
        String output = filter(input);
        assertEquals("ran\r\n  ",output);
    }

    @Test
    public void filter_zsh_osc2_osc1_whoami(){
        /*
        bytes=[  27, 93, 50, 59,119,104,111, 97,109,105,  7,  27, 93, 49, 59,119,104,111, 97,109,105,  7]
        chars=['\e',']','2',';','w','h','o','a','m','i','','\e',']','1',';','w','h','o','a','m','i','']
        indxs=[   0,  1,  2,  3,  4,  5,  6,  7,  8,  9, 10,  11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21]
         */
        String input = new String(new byte[]{27, 93, 50, 59,119,104,111, 97,109,105,  7,  27, 93, 49, 59,119,104,111, 97,109,105,  7});
        String output = filter(input);
    }

    @Test
    public void filter_tres(){
        String input = "uno\r\ndos\r\ntres\n";
        String output = filter(input);
        assertEquals("uno\r\ndos\r\ntres\n",output);
    }

    @Test
    public void filter_mid(){
        String input = "  \u001b[Kbar";
        assertEquals("expect to remove the escape:","  bar",filter(input));
    }

    @Test
    public void no_filter(){
        String input="foo";
        assertEquals("input should equal output",input,filter(input));
    }
    @Test
    public void buffer_all(){
        String input="\u001b[0;1;0";
        assertEquals("input should all be buffered","",filter(input));
    }
    @Test
    public void buffer_tail(){
        String input="foo\u001b[";
        assertEquals("should only buffer tail","foo",filter(input));
    }
    @Test
    public void filter_preexec(){
        String input="\u001b]777;preexec\u001b\\foo";
        assertEquals("should only buffer tail","foo",filter(input));
    }

    @Test
    public void filter_K_noDigit(){
        String input="foo\u001b[K";
        assertEquals("should only be foo","foo",filter(input));
    }
    @Test
    public void filter_J_noDigit(){
        String input="foo\u001b[J";
        assertEquals("should only be foo","foo",filter(input));
    }
    @Test
    public void filter_all(){
        String input="\u001b[0m";
        assertEquals("all input should be filtered","",filter(input));
    }
    @Test
    public void filter_questionMark_1h(){
        String input="\u001b[?1h";
        assertEquals("all input should be filtered","",filter(input));
    }
    @Test
    public void filter_equal(){
        String input="\u001b=";
        assertEquals("all input should be filtered","",filter(input));
    }
    @Test
    public void filter_greaterThan(){
        String input="\u001b>";
        assertEquals("all input should be filtered","",filter(input));
    }
    @Test
    public void filter_all_complex(){
        String input="\u001b[0;1;2;3m";
        assertEquals("all input should be filtered","",filter(input));

    }
    @Test
    public void filter_head(){
        String input="\u001b[0mm";
        assertEquals("header should be filtered","m",filter(input));
    }
    @Test
    public void filter_tail(){
        String input="m\u001b[0m";
        assertEquals("tail should be filtered","m",filter(input));
    }

    @Test @Ignore //TODO does this occur in terminals? need to change looping if it does
    public void filter_escape_inside_escape(){
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        EscapeFilteredStream stream = new EscapeFilteredStream();
        stream.addStream("baos",outputStream);

        try {
            stream.write("x\u001b[".getBytes());
            stream.write("\u001b[0m".getBytes());
            stream.write("0mxx".getBytes());
        } catch (IOException e) {
                fail("exception writing to stream:"+e.getMessage());
                e.printStackTrace();
        }

        String output = new String(outputStream.toByteArray());
            assertEquals("nested escapes should be filtered","xxx",output);
    }
    @Test
    public void filter_osc3008(){
        assertEquals("osc3008 should be filtered","0",filter("\u001b]3008;a=3;b=2;\u001b\\0"));
        assertEquals("osc3008 should be filtered","0",filter("\u001b]3008;a=3;b=2;\u001b\\0\u001b]3008;a=3;b=2;\u001b\\"));
        assertEquals("osc3008 should be filtered","",filter("\u001b]3008;a=3;b=2;\u001b\\\u001b]3008;a=3;b=2;\u001b\\"));
    }
    @Test
    public void write_osc3008_separate_writes() throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        EscapeFilteredStream stream = new EscapeFilteredStream();
        stream.addStream("baos",outputStream);
        stream.write(EscapeFilteredStream.OSC_3008_PREFIX);
        stream.write(";a=1;b=2;".getBytes());
        stream.write(EscapeFilteredStream.OSC_3008_SUFFIX);
        String output =  new String(outputStream.toByteArray());
        assertEquals("nothing should have written so far","",output);

        stream.write("a".getBytes());
        output =  new String(outputStream.toByteArray());
        assertEquals("should see a","a",output);
    }
    @Test
    public void write_osc2_separte_writes() throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        EscapeFilteredStream stream = new EscapeFilteredStream();
        stream.addStream("baos",outputStream);
        stream.write(EscapeFilteredStream.OSC_2_PREFIX);
        stream.write("foo\r\n".getBytes());
        stream.write(EscapeFilteredStream.OSC_2_SUFFIX);
        String output =  new String(outputStream.toByteArray());
        assertEquals("nothing should have written so far","",output);
    }
    @Test
    public void write_osc1_separte_writes() throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        EscapeFilteredStream stream = new EscapeFilteredStream();
        stream.addStream("baos",outputStream);
        stream.write(EscapeFilteredStream.OSC_1_PREFIX);
        stream.write("foo\r\n".getBytes());
        stream.write(EscapeFilteredStream.OSC_1_SUFFIX);
        String output =  new String(outputStream.toByteArray());
        assertEquals("nothing should have written so far","",output);
    }

    @Test
    public void isCompleteEscapeSequence_osc3008(){
        EscapeFilteredStream fs = new EscapeFilteredStream();
        byte b[] = "\u001b]3008;a=3;\u001b\\a".getBytes();

        assertFalse(fs.isCompleteEscapeSequence(b,0,2));
        assertFalse(fs.isCompleteEscapeSequence(b,0,3));
        assertFalse(fs.isCompleteEscapeSequence(b,0,4));
        assertFalse(fs.isCompleteEscapeSequence(b,0,5));
        assertFalse(fs.isCompleteEscapeSequence(b,0,6));
        assertFalse(fs.isCompleteEscapeSequence(b,0,7));
        assertFalse(fs.isCompleteEscapeSequence(b,0,8));
        assertFalse(fs.isCompleteEscapeSequence(b,0,9));
        assertFalse(fs.isCompleteEscapeSequence(b,0,10));
        assertFalse(fs.isCompleteEscapeSequence(b,0,11));
        assertFalse(fs.isCompleteEscapeSequence(b,0,12));
        assertTrue(fs.isCompleteEscapeSequence(b,0,13));
        assertFalse(fs.isCompleteEscapeSequence(b,0,14));
        assertFalse(fs.isCompleteEscapeSequence(b,0,15));

    }
    @Test
    public void escapeLength_ocs2(){
        String input;
        input = new String(new byte[]{ 27, 93, 50, 59,101, 99,104,111, 32, 34,114, 97,110, 34,  7,  27, 93, 49, 59,101, 99,104,111,  7,114, 97,110,  13,  10,  27, 91, 49,109,  27, 91, 55,109, 35,  27, 91, 50, 55,109,  27, 91, 49,109,  27, 91, 48,109, 32, 32});
        assertEquals(15,new EscapeFilteredStream().escapeLength(input.getBytes(),0,input.getBytes().length));
        input = new String(new byte[]{ 27, 93, 50, 59,101, 99});
        assertEquals(6,new EscapeFilteredStream().escapeLength(input.getBytes(),0,input.getBytes().length));
    }

    @Test
    public void escapeLength_ocs1_after_osc2(){
        byte[] input = new byte[]{27, 93, 50, 59,119,104,111, 97,109,105,  7,  27, 93, 49, 59,119,104,111, 97,109,105, 7};
        int length = new EscapeFilteredStream().escapeLength(input,11,input.length-11);
        assertEquals("should match 11 characters to end of input",11,length);
    }

    @Test
    public void escapeLength_osc3008() {
        String input;
        assertEquals("partial osc3008 prefix",2,new EscapeFilteredStream().escapeLength( (input="\u001b]").getBytes(),0,input.getBytes().length));
        assertEquals("partial osc3008 prefix",3,new EscapeFilteredStream().escapeLength( (input="\u001b]3").getBytes(),0,input.getBytes().length));
        assertEquals("partial osc3008 prefix",4,new EscapeFilteredStream().escapeLength( (input="\u001b]30").getBytes(),0,input.getBytes().length));
        assertEquals("partial osc3008 prefix",5,new EscapeFilteredStream().escapeLength( (input="\u001b]300").getBytes(),0,input.getBytes().length));
        assertEquals("partial osc3008 prefix",6,new EscapeFilteredStream().escapeLength( (input="\u001b]3008").getBytes(),0,input.getBytes().length));
        assertEquals("partial osc3008 prefix",7,new EscapeFilteredStream().escapeLength( (input="\u001b]3008;").getBytes(),0,input.getBytes().length));
        assertEquals("partial osc3008 prefix",8,new EscapeFilteredStream().escapeLength( (input="\u001b]3008;a").getBytes(),0,input.getBytes().length));
        assertEquals("partial osc3008 prefix",9,new EscapeFilteredStream().escapeLength( (input="\u001b]3008;a=").getBytes(),0,input.getBytes().length));
        assertEquals("partial osc3008 prefix",10,new EscapeFilteredStream().escapeLength( (input="\u001b]3008;a=3").getBytes(),0,input.getBytes().length));
        assertEquals("partial osc3008 prefix",11,new EscapeFilteredStream().escapeLength( (input="\u001b]3008;a=3\u001b").getBytes(),0,input.getBytes().length));
        assertEquals("partial osc3008 prefix",12,new EscapeFilteredStream().escapeLength( (input="\u001b]3008;a=3\u001b\\").getBytes(),0,input.getBytes().length));
        assertEquals("partial osc3008 prefix",12,new EscapeFilteredStream().escapeLength( (input="\u001b]3008;a=3\u001b\\a").getBytes(),0,input.getBytes().length));
    }
    @Test
    public void escapeLength(){
        EscapeFilteredStream fs = new EscapeFilteredStream();

        String input;

        input = "bar";
        assertEquals("no escape found",0,fs.escapeLength(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[";
        assertEquals("partial match header",2,fs.escapeLength(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[0";
        assertEquals("partial match header digit",3,fs.escapeLength(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[0;";
        assertEquals("partial match ;",4,fs.escapeLength(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[2;";
        assertEquals("partial match ; OCS2 set title",4,fs.escapeLength(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[1;";
        assertEquals("partial match ; OCS1 set tab",4,fs.escapeLength(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[0;1";
        assertEquals("partial match ; digit",5,fs.escapeLength(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[0m";
        assertEquals("full match",4,fs.escapeLength(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[K";
        assertEquals("full match",input.getBytes().length,fs.escapeLength(input.getBytes(),0,input.getBytes().length));

        input = "x";
        assertEquals("no match",0,fs.escapeLength(input.getBytes(),0,input.getBytes().length));
        input = "\u001bx";
        assertEquals("no match",0,fs.escapeLength(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[x";
        assertEquals("no match",0,fs.escapeLength(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[0x";
        assertEquals("no match",0,fs.escapeLength(input.getBytes(),0,input.getBytes().length));

//        input = "\u001b[0;x";//this was wrong, it is actually a full partial match to title setting
//        assertEquals("no match",0,fs.escapeLength(input.getBytes(),0,input.getBytes().length));

        //Xterm terminal title
        byte[] bytes = new byte[]{  27, 93, 48, 59, 64, 50,100,101, 56, 52, 98, 50, 99, 50, 48, 51, 53, 58, 47,  7};
        assertEquals("full match",bytes.length,fs.escapeLength(bytes,0,bytes.length));
        bytes = new byte[]{  27, 93, 48, 59, 64, 50,100,101, 56, 52, 98, 50, 99, 50, 48, 51, 53, 58, 47,  7, 69};
        assertEquals("match all but last character",bytes.length-1,fs.escapeLength(bytes,0,bytes.length));
        bytes = new byte[]{  27, 93, 48, 59, 64, 50,100,101, 56, 52, 98, 50, 99, 50, 48, 51, 53, 58, 47};
        assertEquals("full match",bytes.length,fs.escapeLength(bytes,0,bytes.length));

    }

    @Test
    public void isCompleteEscapeSequence(){
        EscapeFilteredStream fs = new EscapeFilteredStream();
        String input;
        input = "x";
        assertFalse("not escaped",fs.isCompleteEscapeSequence(input.getBytes(),0,input.getBytes().length));
        input = "\u001b";
        assertFalse("not escaped",fs.isCompleteEscapeSequence(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[";
        assertFalse("not escaped",fs.isCompleteEscapeSequence(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[0";
        assertFalse("not escaped",fs.isCompleteEscapeSequence(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[0;";
        assertFalse("not escaped",fs.isCompleteEscapeSequence(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[0m";
        assertTrue("escaped",fs.isCompleteEscapeSequence(input.getBytes(),0,input.getBytes().length));
        input = "\u001b[0;1m";
        assertTrue("escaped",fs.isCompleteEscapeSequence(input.getBytes(),0,input.getBytes().length));
        byte[] bytes = new byte[]{  27, 93, 48, 59, 64, 50,100,101, 56, 52, 98, 50, 99, 50, 48, 51, 53, 58, 47,  7};
        assertTrue("escaped",fs.isCompleteEscapeSequence(bytes,0,bytes.length));
        bytes = new byte[]{  27, 93, 48, 59, 64, 50,100,101, 56, 52, 98, 50, 99, 50, 48, 51, 53, 58, 47,  7, 69};
        assertTrue("escaped",fs.isCompleteEscapeSequence(bytes,0,bytes.length));
        bytes = new byte[]{  27, 93, 48, 59, 64, 50,100,101, 56, 52, 98, 50, 99, 50, 48, 51, 53, 58, 47};
        assertFalse("not escaped",fs.isCompleteEscapeSequence(bytes,0,bytes.length));
        input = "#\u001b[m";
        assertTrue("escaped",fs.isCompleteEscapeSequence(input.getBytes(),0,input.getBytes().length));
    }


}
