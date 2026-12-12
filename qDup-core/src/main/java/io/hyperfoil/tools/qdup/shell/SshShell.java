package io.hyperfoil.tools.qdup.shell;

import io.hyperfoil.tools.qdup.Host;
import io.hyperfoil.tools.qdup.SecretFilter;
import io.hyperfoil.tools.qdup.cmd.Cmd;
import io.hyperfoil.tools.qdup.stream.SessionStreams;
import io.hyperfoil.tools.yaup.StringUtil;
import io.hyperfoil.tools.yaup.json.Json;

import java.io.*;
import java.util.*;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * This shell uses an ssh connection. SshShell can use either identity files or username and password authentication.
 * The authentication mechanism is based on the information in the Host used to connect the shell.
 */
public class SshShell extends AbstractShell{

    private long timeout = 10_000;

    //for ProcessBuilder
    private Thread readerThread;
    private Process shellProcess;
    private final AtomicInteger connectCounter = new AtomicInteger(0);
    //for JumpHost
    private AbstractShell shell;

/*    private static class ExecWatcher implements ChannelListener {

        Consumer<String> callback;
        ByteArrayOutputStream baos;
        String name;

        public ExecWatcher(String name, Runnable callback) {
            this.name = name;
            this.callback = a -> callback.run();
            this.baos = null;
        }

        public ExecWatcher(String name, Consumer<String> callback, ByteArrayOutputStream baos) {
            this.name = name;
            this.callback = callback;
            this.baos = baos;
        }

        @Override
        public void channelInitialized(Channel channel) {
        }

        @Override
        public void channelOpenSuccess(Channel channel) {
        }

        @Override
        public void channelOpenFailure(Channel channel, Throwable reason) {
            if (callback != null) {

            }
        }

        @Override
        public void channelStateChanged(Channel channel, String hint) {
        }

        @Override
        public void channelClosed(Channel channel, Throwable reason) {
            String response = baos != null ? baos.toString() : "";
            callback.accept(response);
        }
    }
    private class SessionWatcher implements ChannelListener {
        @Override
        public void channelInitialized(Channel channel) {
        }

        @Override
        public void channelOpenSuccess(Channel channel) {
        }

        @Override
        public void channelOpenFailure(Channel channel, Throwable reason) {
        }

        @Override
        public void channelStateChanged(Channel channel, String hint) {
        }

        @Override
        public void channelClosed(Channel channel, Throwable reason) {
            if(Status.Closing.equals(status)){

            }else{
                Status previousStatus = status;
                if(!Status.Connecting.equals(status)){
                    statusUpdater.set(SshShell.this,Status.Disconnected); //only change to disconnected if not connecting
                }
                //release any permits
                if(isActive()){
                    if(Status.Ready.equals(previousStatus)){
                        logger.warn("reconnect invoking semaphoreCallback due to active command during disconnect\n  command:"+getFilter().filter(currentAction.getCommand()));
                        if(getSessionStreams()!=null) {
                            String output = getShOutput(true);
                            if(semaphoreCallback!=null){
                                semaphoreCallback.accept("SessionWatcher");
                            }
                            //callback(output);
                        }
                    }else{
                        if(permits() == 0) {
                            if(shellLock.hasQueuedThreads()){
                            }
                            actionUpdater.set(SshShell.this,null);
                            shellLock.release();
                        }
                        //ensureConnected();
                    }
                }else{
                    //ensureConnected();
                    //reconnect();
                }
            }
        }
    }*/


    public SshShell(String name,Host host, String setupCommand, ScheduledThreadPoolExecutor executor, SecretFilter filter, String tracePath) {
        super(name,host, setupCommand, executor, filter, tracePath);
    }

    @Override
    void updateSessionStream(SessionStreams sessionStreams){

//        channelShell.setOut(getSessionStreams());//efs or ss
//        channelShell.setErr(getSessionStreams());//PROMPT goes to error stream so have to listen there too
    }
    @Override
    PrintStream connectShell() {
        PrintStream printStream;
        if(isOpen()){
            return commandStream;
        }
        statusUpdater.set(this,Status.Connecting);
        if(shellProcess!=null){
            statusUpdater.set(this,Status.Closing);//setting to closing due to onExit hanlder
            shellProcess.destroyForcibly();
            if (!Status.Disconnected.equals(status)) {
                logger.error("unexpected ssh connection state closing existing ssh process to "+getHost());
            }
            statusUpdater.set(this,Status.Connecting);
        }
        Json json = new Json();
        json.set("host",getHost().toJson(false));
        //json.set("knownHost",hasKnownHosts()?getKnownHosts():false);
        json.set("knownHost",false);
        if(getHost().hasNonDefaultIdentity()){
            json.set("identity",getHost().getIdentity());
        }else{
            json.set("identity",null);
        }

        List<String> newPopulated = Cmd.populateList(json,List.of(
                "${{= (host.password || host.passphrase) ? `/usr/bin/sshpass` : \"\"}}",
                "${{=host.passphrase ? `-P` : \"\"}}","${{=host.passphrase ? `passphrase` : \"\"}}",
                "${{=(host.password || host.passphrase) ? `-p` : \"\"}}",
                "${{=host.password ? '${{host.password:}}' : '${{host.passphrase:}}'}}",
                "/usr/bin/ssh",
                "-tt",
                "-o","IdentityAgent=none",
                "-o","${{=knownHost ? 'UserKnownHostsFile=\"${{knownHost:}}\"' : 'UserKnownHostsFile=/dev/null'}}",
                "-o","${{=host.password ? `PubkeyAuthentication=no`: `PubkeyAuthentication=yes`}}",
                "-o","${{=host.password ?  `PreferredAuthentications=password,keyboard-interactive` : `PreferredAuthentications=publickey`}}",
                "${{=identity ? `-i${{identity:}}`: ''}}",
                "${{=identity ? '-oIdentitiesOnly=yes': ''}}",
                "${{=host.port ? `-p${{host.port:}}` : ''}}",
                "-oStrictHostKeyChecking=no",
                "-oControlMaster=no",
                "-oControlPath=none",
                "${{host.username}}@${{host.hostname}}",
                "${{=host['jump-host'] ? '' : '${{=host['is-shell'] ? 'stty cols 10240; ' : '' }}' }}${{=host['is-shell'] ? 'exec $SHELL -l' : ''}}"
        )); //todo test if works on mac
        if(Cmd.hasPatternReference(newPopulated, StringUtil.PATTERN_PREFIX)){
            logger.error("failed to populate connect command for "+getHost()+"\n"+newPopulated.stream().collect(Collectors.joining("\n")));
            return null;
        }
        if(getHost().hasJumpHost()){
            shell = AbstractShell.getShell(getName()+"-jumphost",getHost().getJumphost(),getScheduledExector(),getFilter(),tracePath);
            if(shell == null || ! (shell.isOpen() && shell.isReady())){
                logger.errorf("failed to connect %s shell for jumphost to %s",getHost().isLocal() ? "local" : "remote", getHost().getSafeString());
                return null;
            }
            String command = ContainerShell.populateList(newPopulated,json);
            if(command.contains(StringUtil.PATTERN_PREFIX)){
                logger.error("failed to populate command "+command);
                return null;
            }
            shell.sh(command,false,null,null);
            commandStream = shell.commandStream;
            setSessionStreams(shell.getSessionStreams());
            //shell.setSessionStreams(getSessionStreams());

            return commandStream;

        }else{
            //based on LocalShell's ProcessBuilder
            ProcessBuilder pb = new ProcessBuilder(newPopulated);
            pb.environment().put("TERM","xterm");
            pb.environment().put("COLUMNS","10240");
            pb.directory(new File(System.getProperty("user.home")));
            pb.redirectErrorStream(true);
            try {
                shellProcess = pb.start();
                shellProcess.onExit().thenRun(()->{
                   if(!Status.Closing.equals(status)){

//                       statusUpdater.set(this,Status.Disconnected);
                       commandStream = null;//close current session stream
                       //shellProcess = null;

                   }
                });
                printStream = new PrintStream(shellProcess.getOutputStream());
            } catch (IOException e) {
                logger.error(getName()+" failed to start shell process",e);
                return null;
            }
            int count = connectCounter.getAndIncrement() + 1;
            readerThread = new Thread(()->{
                InputStream in = shellProcess.getInputStream();
                byte[] buff = new byte[10 * 1024];
                //TODO this is not the best way to watch a buffer and pass to a stream
                int len = 0;
                try {
                    while (!Status.Closing.equals(status) && (len = in.read(buff, 0, buff.length-1)) >= 0 && connectCounter.get() == count) {
                        if( len>0 ) {
                            getSessionStreams().write(buff, 0, len);
                        }
                    }
                    //from sessionWatcher
                    if(Status.Closing.equals(status)){

                    }else{
                        Status previousStatus = status;
                        if(!Status.Connecting.equals(status)){
                            statusUpdater.set(SshShell.this,Status.Disconnected); //only change to disconnected if not connecting
                        }
                        //release any permits
                        if(isActive()){
                            if(Status.Ready.equals(previousStatus)){
                                logger.warn("invoking semaphoreCallback due to active command during disconnect\n  command:"+getFilter().filter(currentAction.getCommand()));
                                if(getSessionStreams()!=null) {
                                    String output = getShOutput(true);
                                    if(semaphoreCallback!=null){
                                        semaphoreCallback.accept("SessionWatcher");
                                    }
                                    //callback(output);
                                }
                            }else{
                                if(permits() == 0) {
                                    if(shellLock.hasQueuedThreads()){
                                    }
                                    actionUpdater.set(SshShell.this,null);
                                    shellLock.release();
                                }
                                //ensureConnected();
                            }
                        }else{
                            //ensureConnected();
                            //reconnect();
                        }
                    }
                    //
                } catch (IOException e) {
                    if(!Status.Closing.equals(status)){
                        logger.error(getName()+" error reading from shell stream while status = "+status,e);
                    }

                }
                logger.debugf("%s local reader thread is stopping len=%d connectCounter=%d count=%d",getName(),len,connectCounter.get(),count);
            });
            readerThread.setDaemon(false);
            readerThread.start();
            if(!shellProcess.isAlive()){
                logger.error("Failed to connect shell for "+getHost().getSafeString()+"\n"+getSessionStreams().printBuffers());
                return null;
            }
            return printStream;
        }
    }

    @Override
    public void exec(String command, Consumer<String> callback) {
        Json json = new Json();
        json.set("host",getHost().toJson(false));
        //json.set("knownHost",hasKnownHosts()?getKnownHosts():false);
        json.set("knownHost",false);
        if(getHost().hasNonDefaultIdentity()){
            json.set("identity",getHost().getIdentity());
        }
        List<String> newPopulated = Cmd.populateList(json,List.of(
                "${{=host.password ? `/usr/bin/sshpass` : \"\"}}","${{=host.password ? `-p` : \"\"}}","${{=host.password ? `${host.password}` : \"\"}}",
                "${{=host.passphrase ? `/usr/bin/sshpass` : \"\"}}","${{=host.passphrase ? `-p` : \"\"}}","${{=host.passphrase ? `${host.passphrase}` : \"\"}}",
                "/usr/bin/ssh",
                "-tt",
                "-o","LogLevel=ERROR",
                "-o","IdentityAgent=none",
                "${{=knownHost ? '-o UserKnownHostsFile=\"${{knownHost}}\"' : '-o UserKnownHostsFile=/dev/null'}}",
                "${{=host.password ? `-o PubkeyAuthentication=no`:''}}",
                "${{=host.password ?  `-o PreferredAuthentications=password,keyboard-interactive` : ''}}",
                "${{=identity ? '-i${{identity:}}' : ''}}",
                "${{=identity ? '-o IdentitiesOnly=yes': ''}}",
                "${{=host.port ? `-p${{host.port}}` : ''}}",
                "-o StrictHostKeyChecking=no",
                "-o ControlMaster=no",
                "-o ControlPath=none",
                getHost().getUserName()+"@"+getHost().getHostName(),
                command
        ));
        if(getHost().hasJumpHost()){
            AbstractShell execShell = AbstractShell.getShell(getName()+"-jumphost",getHost().getJumphost(),getScheduledExector(),getFilter(),tracePath);
            execShell.connect();
            if(!execShell.isReady()){
                logger.error("failed to connect to jump-host for exec");
                return;
            }
            String sshCommand = ContainerShell.populateList(newPopulated,json);
            execShell.sh(sshCommand,callback);
        }else{
            ProcessBuilder pb = new ProcessBuilder(newPopulated);
            try{
                Process p = pb.start();
                Thread t = new Thread(()->{
                    InputStream in = p.getInputStream();
                    InputStream err = p.getErrorStream();
                    byte[] buff = new byte[10*1024];
                    StringBuilder sb = new StringBuilder();
                    int len = 0;
                    try {
                        while( (len = err.read(buff, 0, buff.length-1)) > 0) {
                            if( len>0 ) {
                                sb.append(new String(buff,0,len));
                            }
                        }
                        while( (len = in.read(buff, 0, buff.length-1)) > 0) {
                            if( len>0 ) {
                                sb.append(new String(buff,0,len));
                            }
                        }

                        callback.accept(sb.toString());
                    }catch (IOException e){
                        logger.error(getName()+" error reading from shell stream",e);
                    }
                    logger.debugf("%s exec reader thread is stopping",getName());
                });
                t.setDaemon(false);
                t.start();

            } catch (IOException e) {
                logger.error(getName()+" could not run "+command,e);
            }
        }
    }

    @Override
    public boolean isOpen(){
        return getHost().hasJumpHost() ? (shell != null && shell.isOpen()) : readerThread!=null && shellProcess!=null && shellProcess.isAlive();
    }

    @Override
    public AbstractShell copy() {
        return new SshShell(
                getName(),
                getHost(),
                setupCommand,
                executor,
                getFilter(),
                tracePath
        );
    }

    @Override
    public void close() {
        statusUpdater.set(this,Status.Closing);
        if(readerThread!=null && readerThread.isAlive()){
            connectCounter.incrementAndGet();
        }
        if(shellProcess!=null && shellProcess.isAlive()){
            try{
                shellProcess.destroy();
                shellProcess.waitFor(1,TimeUnit.SECONDS);
            }catch (InterruptedException e){
                logger.error(getName()+" error while waiting for shell to stop",e);
            }
        }
    }
}
