package io.hyperfoil.tools.qdup.shell;

import io.hyperfoil.tools.qdup.Host;
import io.hyperfoil.tools.qdup.SecretFilter;
import io.hyperfoil.tools.qdup.SshTestBase;
import io.hyperfoil.tools.qdup.State;
import io.hyperfoil.tools.qdup.config.yaml.HostDefinition;
import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

public class SshShellTest extends SshTestBase {


    @Test(timeout = 10_000)
    public void sh_without_connect(){
        Host host = getHost();
        AbstractShell shell = new SshShell(
                "sh_without_connect",
                host,
                "",
                new ScheduledThreadPoolExecutor(2),
                new SecretFilter(),
                null
        );

        assertFalse("shell should not be open",shell.isOpen());
        assertFalse("shell should not be ready",shell.isReady());
        shell.connect();
        try {
            String dateResponse = shell.shSync("date +%s");
            assertNotNull("response should not be null",dateResponse);
            assertTrue("response should be a number: "+dateResponse,dateResponse.trim().matches("^\\d+$"));
        }catch(Exception e){
            fail("should not throw exception: "+e.getMessage());
        }
    }
    @Test(/*timeout = 10_000*/)
    public void sh_wrong_username(){
        HostDefinition hostDefinition = new HostDefinition(getHost().toJson());
        hostDefinition.set(HostDefinition.USERNAME, "wrong");
        Host host = hostDefinition.toHost(null,(s)->null);

        AbstractShell shell = new SshShell(
                "sh_wrong_username",
                host,
                "",
                new ScheduledThreadPoolExecutor(2),
                new SecretFilter(),
                null
        );

        assertFalse("shell should not be open",shell.isOpen());
        assertFalse("shell should not be ready",shell.isReady());
        shell.connect();
        assertFalse("shell should not be open",shell.isOpen());
        assertFalse("shell should not be ready",shell.isReady());

    }
    @Test(timeout = 10_000)
    public void something_longer_than_default_columns(){
        Host host = getHost();
        AbstractShell shell = new SshShell(
                "sh_without_connect",
                host,
                "",
                new ScheduledThreadPoolExecutor(2),
                new SecretFilter(),
                null
        );

        assertFalse("shell should not be open",shell.isOpen());
        assertFalse("shell should not be ready",shell.isReady());
        shell.connect();
        try {
            String dateResponse = shell.shSync("export __foo=$?; echo $(date +%s)$(date +%s)$(date +%s)$(date +%s)$(date +%s)$(date +%s)$(date +%s)$(date +%s);  (exit $__foo)");
            assertNotNull("response should not be null",dateResponse);
            assertTrue("response should be a number: "+dateResponse,dateResponse.trim().matches("^\\d+$"));
        }catch(Exception e){
            fail("should not throw exception: "+e.getMessage());
        }
    }

    /**
     * Reproduces the stray ")" seen in UploadTest#upload_resolve_path.
     * Upload resolves a destination containing a bash variable with this exact command.
     * The prompt plus the command is longer than the default 80 column pty so the echoed command wraps
     * and the redraw (" \r)\n\r") ends up in the response.
     */
    @Test(timeout = 10_000)
    public void shSync_command_wider_than_pty_has_no_wrap_artifacts(){
        Host host = getHost();
        AbstractShell shell = new SshShell(
                "shSync_command_wider_than_pty",
                host,
                "",
                new ScheduledThreadPoolExecutor(2),
                new SecretFilter(),
                null
        );
        shell.connect();
        assertTrue("shell should be open",shell.isOpen());
        shell.shSync("export FOLDER=foo");

        String response = shell.shSync("export __qdup_ec=$?; echo ./${FOLDER}/$FOLDER/; (exit $__qdup_ec)");

        assertEquals("response should only contain the echoed path but was: "+response.replace("\r","\\r").replace("\n","\\n"),"./foo/foo/",response);
    }

}
