package io.hyperfoil.tools.qdup;

import io.hyperfoil.tools.qdup.cmd.Dispatcher;
import io.hyperfoil.tools.qdup.config.RunConfig;
import io.hyperfoil.tools.qdup.config.RunConfigBuilder;
import io.hyperfoil.tools.qdup.config.yaml.HostDefinition;
import io.hyperfoil.tools.qdup.config.yaml.Parser;
import io.hyperfoil.tools.qdup.shell.AbstractShell;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.shaded.org.checkerframework.checker.units.qual.A;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.stream.Collectors;

import static org.junit.Assert.*;

public class JumpHostTest extends SshTestBase {

    private static GenericContainer jumpHostContainer;
    private static GenericContainer targetContainer;

    private static Network network;

    private static final ScheduledThreadPoolExecutor SCHEDULED_THREAD_POOL_EXECUTOR = new ScheduledThreadPoolExecutor(4);

    @BeforeClass
    public static void createContainer() {
        setIdentityFilePerms(getPath("keys"), getKeyDirPerms());
        setIdentityFilePerms(getPath("keys/qdup"), getPrivKeyPerms());
        setIdentityFilePerms(getPath("keys/qdup.password"), getPrivKeyPerms());


        try {
            network = Network.newNetwork();
            jumpHostContainer = createSshContainer(getPath("keys/qdup.password.pub"),getPath("keys/qdup.password"),"Dockerfile","local/qdup-testcontainer-jumphost");
            jumpHostContainer.withNetwork(network);
            jumpHostContainer.withNetworkAliases("jumphost");
            jumpHostContainer.start();
            targetContainer = createSshContainer(getPath("keys/qdup.password.pub"),getPath("keys/qdup.password"),"Dockerfile","local/qdup-testcontainer-target");
            targetContainer.withNetwork(network);
            targetContainer.withNetworkAliases("target");
            targetContainer.start();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }


    }
    @AfterClass
    public static void stopContainer() {
        if(jumpHostContainer!=null && jumpHostContainer.isRunning()) {
            jumpHostContainer.stop();
        }
        if(targetContainer!=null && targetContainer.isRunning()) {
            targetContainer.stop();
        }
        if(network!=null){
            network.close();
        }
    }
    @Test
    public void jumpHost_password_targetHost_password() throws Exception {
        Host jumpHost = new Host("root",jumpHostContainer.getHost(),"password",jumpHostContainer.getMappedPort(22));
        String identity = getPath("keys/qdup.password").toString();
        //jumpHost.setIdentity(identity);
        Host targetHost = new Host("root","target","password",22);
        targetHost.setJumpHost(jumpHost);

        assertTrue(targetHost.hasJumpHost());

        AbstractShell targetShell = AbstractShell.getShell("target",targetHost,SCHEDULED_THREAD_POOL_EXECUTOR,new SecretFilter(),"");

        String response = targetShell.shSync("uname -a");
        String containerId = targetContainer.getContainerId().substring(0,12);
        assertTrue("expect target containerId to be in uname -a output\n uname -a: "+response+"\n containerId: "+containerId,response.contains(containerId));
   }
   @Test
   public void jumpHost_identity_targetHost_password() throws Exception {
        Host jumpHost = new Host("root",jumpHostContainer.getHost(),null,jumpHostContainer.getMappedPort(22));
        String identity = getPath("keys/qdup.password").toString();
        jumpHost.setIdentity(identity);
        jumpHost.setPassphrase("password");
        Host targetHost = new Host("root","target","password",22);
        targetHost.setJumpHost(jumpHost);

        assertTrue(targetHost.hasJumpHost());

        AbstractShell targetShell = AbstractShell.getShell("target",targetHost,SCHEDULED_THREAD_POOL_EXECUTOR,new SecretFilter(),"");

        String response = targetShell.shSync("uname -a");
        String containerId = targetContainer.getContainerId().substring(0,12);
        assertTrue("expect target containerId to be in uname -a output\n uname -a: "+response+"\n containerId: "+containerId,response.contains(containerId));
   }
    @Test
    public void jumpHost_identity_targetHost_passphrase() throws Exception {
        Host jumpHost = new Host("root",jumpHostContainer.getHost(),null,jumpHostContainer.getMappedPort(22));
        String identity = getPath("keys/qdup.password").toString();
        String passphraseIdentity = getPath("keys/qdup.password").toString();
        jumpHost.setIdentity(passphraseIdentity);
        jumpHost.setPassphrase("password");
        Host targetHost = new Host("root","target",null,22);
        targetHost.setIdentity("/root/.ssh/key");
        targetHost.setPassphrase("password");

        targetHost.setJumpHost(jumpHost);
        assertTrue(targetHost.hasJumpHost());
        AbstractShell targetShell = AbstractShell.getShell("target",targetHost,SCHEDULED_THREAD_POOL_EXECUTOR,new SecretFilter(),"");
        String response = targetShell.shSync("uname -a");
        String containerId = targetContainer.getContainerId().substring(0,12);
        assertTrue("expect target containerId to be in uname -a output\n uname -a: "+response+"\n containerId: "+containerId,response.contains(containerId));
    }

    @Test
    public void local_upload() throws IOException {
        Host jumpHost = new Host("root",jumpHostContainer.getHost(),null,jumpHostContainer.getMappedPort(22));
        String identity = getPath("keys/qdup.password").toString();
        jumpHost.setIdentity(identity);
        jumpHost.setPassphrase("password");
        //have to use password on target because jumphost will not have the identity private key
        Host targetHost = new Host("root","target","password",22);
        targetHost.setJumpHost(jumpHost);

        assertTrue(targetHost.hasJumpHost());

        AbstractShell targetShell = AbstractShell.getShell("target",targetHost,SCHEDULED_THREAD_POOL_EXECUTOR,new SecretFilter(),"");

        Local local = new Local();

        File tmp = File.createTempFile("qdup","upload");
        Files.write(tmp.toPath(),"test".getBytes());

        boolean uploaded = local.upload(tmp.getPath(),"/tmp/uploaded",targetHost);
        assertTrue("file should have uploaded",uploaded);

        String response = targetShell.shSync("cat /tmp/uploaded");

        assertEquals("test",response);

    }

    @Test
    public void local_download() throws IOException {
        Host jumpHost = new Host("root",jumpHostContainer.getHost(),null,jumpHostContainer.getMappedPort(22));
        String identity = getPath("keys/qdup.password").toString();
        jumpHost.setIdentity(identity);
        jumpHost.setPassphrase("password");
        //have to use password on target because jumphost will not have the identity private key
        Host targetHost = new Host("root","target","password",22);
        targetHost.setJumpHost(jumpHost);

        assertTrue(targetHost.hasJumpHost());

        AbstractShell targetShell = AbstractShell.getShell("target",targetHost,SCHEDULED_THREAD_POOL_EXECUTOR,new SecretFilter(),"");

        targetShell.shSync("echo 'test' > /tmp/found");

        File tmp = Files.createTempDirectory("qdup-download").toFile();
        Local local = new Local();

        boolean downloaded = local.download("/tmp/found",tmp.getPath(),targetHost);

        assertTrue("file should have downloaded",downloaded);
        String content = Files.readString(Path.of(tmp.getPath(),"found")).trim();
        assertEquals("test",content);
    }

    @Test
    public void queue_download(){
        Parser parser = Parser.getInstance();
        parser.setAbortOnExitCode(true);
        RunConfigBuilder builder = getBuilder();

        Host jumpHost = new Host("root",jumpHostContainer.getHost(),null,jumpHostContainer.getMappedPort(22));
        String identity = getPath("keys/qdup.password").toString();
        jumpHost.setIdentity(identity);
        jumpHost.setPassphrase("password");
        Host targetHost = new Host("root","target","password",22);
        targetHost.setJumpHost(jumpHost);
        builder.addHostAlias("jump",new HostDefinition(jumpHost.toJson()));
        builder.addHostAlias("target",new HostDefinition(targetHost.toJson()));
        builder.loadYaml(parser.loadFile("pwd",
                """
                scripts:
                  foo:
                    - sh: echo $(date) > /tmp/date
                    - queue-download: /tmp/date
                    - set-state: RUN.ran true
                roles:
                  doit:
                    hosts: [target]
                    run-scripts: [foo]
                states:
                  ran: false
              """
        ));
        RunConfig config = builder.buildConfig(parser);
        assertFalse("runConfig errors:\n" + config.getErrorStrings().stream().collect(Collectors.joining("\n")), config.hasErrors());
        Dispatcher dispatcher = new Dispatcher();
        Run doit = new Run(tmpDir.toString(), config, dispatcher);
        doit.ensureConsoleLogging();
        doit.run();
        assertFalse("run should not abort",doit.isAborted());
        String downloadPath = doit.getOutputPath()+"/target/";
        File targetFolder = new File(downloadPath);
        assertTrue("missing target folder "+downloadPath,targetFolder.exists());
        File dateFile = new File(downloadPath+"/date");
        assertTrue("missing queue download file "+(downloadPath+"date"),dateFile.exists());
    }

    @Test
    public void looped_jumphost_definition(){
        Parser parser = Parser.getInstance();
        parser.setAbortOnExitCode(true);
        RunConfigBuilder builder = getBuilder();

        Host jumpHost = new Host("root",jumpHostContainer.getHost(),null,jumpHostContainer.getMappedPort(22));
        String identity = getPath("keys/qdup.password").toString();
        jumpHost.setIdentity(identity);
        jumpHost.setPassphrase("password");
        Host targetHost = new Host("root","target","password",22);
        targetHost.setJumpHost(jumpHost);
        builder.addHostAlias("jump",new HostDefinition(jumpHost.toJson()));
        builder.addHostAlias("target",new HostDefinition(targetHost.toJson()));
        builder.loadYaml(parser.loadFile("pwd",
                """
                scripts:
                  foo:
                    - sh: echo $(date) > /tmp/date
                    - queue-download: /tmp/date
                    - set-state: RUN.ran true
                hosts:
                  uno:
                    username: user
                    hostname: host
                    jump-host: dos
                  dos:
                    username: user
                    hostname: host
                    jumph-host: uno
                roles:
                  doit:
                    hosts: [uno]
                    run-scripts: [foo]
                states:
                  ran: false
              """
        ));
        RunConfig config = builder.buildConfig(parser);
        assertTrue("runConfig should not work with looped jump-host", config.hasErrors());
    }

}
