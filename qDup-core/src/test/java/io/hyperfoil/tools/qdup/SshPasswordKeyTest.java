package io.hyperfoil.tools.qdup;

import io.hyperfoil.tools.qdup.cmd.Dispatcher;
import io.hyperfoil.tools.qdup.config.RunConfig;
import io.hyperfoil.tools.qdup.config.RunConfigBuilder;
import io.hyperfoil.tools.qdup.config.yaml.Parser;
import org.junit.BeforeClass;
import org.junit.Ignore;
import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.junit.Assert.*;

public class SshPasswordKeyTest extends SshTestBase{

    @Override
    public String getIdentity() {
        return getPath("keys/qdup.password").toFile().getPath();
    }

    @BeforeClass
    public static void createContainer() {
        try {
            setup(getPath("keys/qdup.password.pub"),getPath("keys/qdup.password"),"local/qdup-testcontainer-passphrase");
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

    }


    @Test(timeout = 20_000) @Ignore("prompts for password and `breaks mvn clean install`")
    public void passphrase_id_missing_password(){
        Parser parser = Parser.getInstance();
        RunConfigBuilder builder = getBuilder();
        builder.loadYaml(parser.loadFile("",
                """
                scripts:
                  echo:
                  - sh: echo "ran"
                  - set-state: RUN.foo
                hosts:
                  local: TARGET_HOST
                roles:
                  doit:
                    hosts: [local]
                    run-scripts: [echo]
                """.replaceAll("TARGET_HOST",getHost().toString())
        ));
        //builder.setPassphrase("password");
        RunConfig config = builder.buildConfig(parser);
        Dispatcher dispatcher = new Dispatcher();
        Run doit = new Run(tmpDir.toString(), config, dispatcher);
        doit.run();
        dispatcher.shutdown();
        State state = config.getState();
        Object found = state.get("foo");
        //we should not be able to find foo because the run should not connect
        assertEquals("we should not be able to find foo because the run should not connect",null,found);
    }
    @Test(timeout = 40_000)
    public void passphrase_id_wrong_password(){
        Parser parser = Parser.getInstance();
        RunConfigBuilder builder = getBuilder();
        builder.loadYaml(parser.loadFile("",
                """
                scripts:
                  echo:
                  - sh: echo "ran"
                  - set-state: RUN.foo
                hosts:
                  local: TARGET_HOST
                roles:
                  doit:
                    hosts: [local]
                    run-scripts: [echo]
                """.replaceAll("TARGET_HOST",getHost().toString())
        ));
        builder.setPassphrase("wrong_password");
        RunConfig config = builder.buildConfig(parser);
        Dispatcher dispatcher = new Dispatcher();
        Run doit = new Run(tmpDir.toString(), config, dispatcher);
        doit.run();
        dispatcher.shutdown();
        State state = config.getState();
        Object found = state.get("foo");
        //we should not be able to find foo because the run should not connect
        assertEquals("we should not be able to find foo because the run should not connect",null,found);
    }
    @Test(timeout = 30_000)
    public void passphrase_id_upload_file(){
        File toSend = null;
        try {
            toSend = File.createTempFile("tmp","local");
            toSend.deleteOnExit();
            Files.write(toSend.toPath(),"foo".getBytes());
            Parser parser = Parser.getInstance();
            RunConfigBuilder builder = getBuilder();
            builder.loadYaml(parser.loadFile("",
                    """
                    scripts:
                      echo:
                      - upload: SRC /tmp/test
                      - sh: cat /tmp/test
                        then:
                        - set-state: RUN.foo
                    hosts:
                      local: TARGET_HOST
                    roles:
                      doit:
                        hosts: [local]
                        run-scripts: [echo]
                    """.replaceAll("TARGET_HOST",getHost().toString()).replaceAll("SRC",toSend.getPath())
            ));
            builder.setPassphrase("password");
            RunConfig config = builder.buildConfig(parser);
            Dispatcher dispatcher = new Dispatcher();
            Run doit = new Run(tmpDir.toString(), config, dispatcher);
            doit.ensureConsoleLogging();
            doit.run();
            dispatcher.shutdown();
            State state = config.getState();
            Object found = state.get("foo");
            assertNotNull("foo should be set in state because the test ran\n"+state.tree(),found);
            assertEquals("foo",found.toString());
        } catch (IOException e) {
            fail(e.getMessage());
        } finally {
            if(toSend !=null && toSend.exists()) {
                toSend.delete();
            }
        }

    }
    @Test(timeout = 30_000)
    public void passphrase_id_correct_password(){
        Parser parser = Parser.getInstance();
        RunConfigBuilder builder = getBuilder();
        builder.loadYaml(parser.loadFile("",
                """
                scripts:
                  echo:
                  - sh: echo "ran"
                  - set-state: RUN.foo
                hosts:
                  local: TARGET_HOST
                roles:
                  doit:
                    hosts: [local]
                    run-scripts: [echo]
                """.replaceAll("TARGET_HOST",getHost().toString())
        ));
        builder.setPassphrase("password");
        RunConfig config = builder.buildConfig(parser);
        Dispatcher dispatcher = new Dispatcher();
        Run doit = new Run(tmpDir.toString(), config, dispatcher);
        doit.run();
        dispatcher.shutdown();
        State state = config.getState();
        Object found = state.get("foo");
        assertNotNull("foo should be set in state because the test ran\n"+state.tree(),found);
        assertEquals("ran",found.toString());
    }


}
