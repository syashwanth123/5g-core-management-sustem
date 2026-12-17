package com.yashwanth.nfmgmt.service;

import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.channel.ClientChannel;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.springframework.stereotype.Service;
import org.w3c.dom.*;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import static java.nio.charset.StandardCharsets.UTF_8;

@Service
public class NetconfService {
    static final String NC="urn:ietf:params:xml:ns:netconf:base:1.0", OGS="urn:yashwanth:open5gs-management";
    static final String END="]]>]]>";
    public record Amf(boolean enabled,String address,int port) {
        public Amf {
            if(address==null || address.split("[.]",-1).length!=4 || port<1 || port>65535)
                throw new IllegalArgumentException();
            for(String part:address.split("[.]",-1))
                if(!part.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(part)>255)
                    throw new IllegalArgumentException();
        }
        public String xml(){
            return "<core xmlns='"+OGS+"'><amf><enabled>"+enabled+"</enabled><address>"+address+
                "</address><port>"+port+"</port></amf></core>";
        }
    }
    public record Request(Boolean enabled,String address,Integer port,Amf baseline){}
    public record Result(String message,Amf running,String xml,boolean writable,boolean undo){}
    private Amf previous,last;
    private final boolean writable="true".equals(System.getenv("NETCONF_ENABLE_COMMIT"));
    private static Element child(Element e,String ns,String name)throws IOException {
        Element found=null;
        for(Node n=e.getFirstChild();n!=null;n=n.getNextSibling())
            if(n instanceof Element x && ns.equals(x.getNamespaceURI()) && name.equals(x.getLocalName())){
                if(found!=null) throw new IOException("Duplicate element");
                found=x;
            }
        if(found==null) throw new IOException("Missing "+name);
        return found;
    }
    static class Wire {
        final InputStream in;
        final OutputStream out;
        int seq;
        Wire(ClientChannel c){ in=new BufferedInputStream(c.getInvertedOut()); out=c.getInvertedIn(); }
        Element receive(String tag)throws Exception {
            ByteArrayOutputStream buf=new ByteArrayOutputStream();
            long tail=0;
            while(true){
                int b=in.read();
                if(b<0 || buf.size()>1048576) throw new IOException("Missing or oversized NETCONF frame");
                buf.write(b);
                tail=((tail<<8)|b)&0xffffffffffffL;
                if(tail==0x5d5d3e5d5d3eL) break;
            }
            var f=DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
            f.setExpandEntityReferences(false);
            var bytes=buf.toByteArray();
            int i=0;
            while(i<bytes.length-6 && Character.isWhitespace(bytes[i])) i++;
            var root=f.newDocumentBuilder().parse(new ByteArrayInputStream(bytes,i,bytes.length-6-i)).getDocumentElement();
            if(!NC.equals(root.getNamespaceURI()) || !tag.equals(root.getLocalName())) throw new IOException("Unexpected reply");
            return root;
        }
        void send(String s)throws IOException {out.write((s+END).getBytes(UTF_8));out.flush();}
        void hello()throws Exception{
            send("<hello xmlns='"+NC+"'><capabilities><capability>urn:ietf:params:netconf:base:1.0</capability></capabilities></hello>");
            var hello=receive("hello");
            child(hello,NC,"session-id");
            var caps=hello.getElementsByTagNameNS(NC,"capability");
            Set<String> values=new HashSet<>();
            for(int i=0;i<caps.getLength();i++) values.add(caps.item(i).getTextContent().trim());
            if(!values.contains("urn:ietf:params:netconf:base:1.0") ||
               !values.contains("urn:ietf:params:netconf:capability:candidate:1.0") ||
               !values.contains("urn:ietf:params:netconf:capability:validate:1.1"))
               throw new IOException("Required NETCONF capability missing");
        }
        Element rpc(String body,String expected)throws Exception{
            String id=Integer.toString(++seq);
            send("<rpc xmlns='"+NC+"' xmlns:nc='"+NC+"' message-id='"+id+"'>"+body+"</rpc>");
            var root=receive("rpc-reply");
            if(!id.equals(root.getAttribute("message-id")) ||
               root.getElementsByTagNameNS(NC,"rpc-error").getLength()>0)
                throw new IOException("RPC "+id+" rejected or mismatched");
            return child(root,NC,expected);
        }
        void ok(String s)throws Exception{rpc(s,"ok");}
        Amf read(String source)throws Exception{
            var data=rpc("<get-config><source><"+source+"/></source><filter type='subtree'><core xmlns='"+OGS+
                "'><amf/></core></filter></get-config>","data");
            var a=child(child(data,OGS,"core"),OGS,"amf");
            String b=child(a,OGS,"enabled").getTextContent().trim();
            if(!Set.of("true","false","1","0").contains(b)) throw new IOException("Invalid boolean");
            return new Amf(b.equals("true")||b.equals("1"),child(a,OGS,"address").getTextContent().trim(),
                           Integer.parseInt(child(a,OGS,"port").getTextContent().trim()));
        }
        void edit(Amf a,boolean test)throws Exception{
            String xml=a.xml();
            for(String k:List.of("enabled","address","port"))
                xml=xml.replace("<"+k+">","<"+k+" nc:operation='replace'>");
            ok("<edit-config><target><candidate/></target><default-operation>none</default-operation><test-option>"+
               (test?"test-only":"test-then-set")+"</test-option><config>"+xml+"</config></edit-config>");
        }
    }
    private Result result(String msg,Amf a){
        return new Result(msg,a,a.xml(),writable,previous!=null && a.equals(last));
    }
    private Result transact(Wire w,String op,Request r)throws Exception{
        if(op.equals("read")) return result("Running configuration retrieved",w.read("running"));
        boolean test=op.equals("validate"), undo=op.equals("rollback");
        if(!test && !writable) throw new IllegalStateException("Commits disabled");
        if(r==null || r.baseline()==null || r.enabled()==null || r.port()==null) throw new IllegalArgumentException();
        Amf target=undo?previous:new Amf(r.enabled(),r.address(),r.port());
        String lock="<target><candidate/></target>";
        w.ok("<lock>"+lock+"</lock>");
        boolean dirty=false;
        try{
            Amf before=w.read("running");
            if(!before.equals(r.baseline()) || !before.equals(w.read("candidate")) ||
               (undo && (!before.equals(last)||target==null)))
                throw new IllegalStateException("Configuration changed. Refresh first.");
            if(test){
                w.edit(target,true);
                if(!before.equals(w.read("candidate"))) throw new IOException("Candidate changed unexpectedly");
                return result("Test accepted. Running configuration unchanged.",before);
            }
            if(before.equals(target)) return result("Already at requested values",before);
            dirty=true;
            w.edit(target,false);
            // Yuma123 2.13 workaround: retain test-then-set and commit validation.
            if(!target.equals(w.read("candidate"))) throw new IOException("Candidate mismatch");
            if(!before.equals(w.read("running"))) throw new IOException("Running changed");
            w.ok("<commit/>");
            dirty=false;
            Amf after=w.read("running");
            if(!after.equals(target)) throw new IOException("Running mismatch");
            previous=undo?null:before;
            last=after;
            return result(undo?"Restore verified":"Commit verified",after);
        }finally{
            try{if(dirty) w.ok("<discard-changes/>");}
            finally{w.ok("<unlock>"+lock+"</unlock>");}
        }
    }
    public synchronized Result execute(String op,Request r)throws Exception{
        String pin=System.getenv("NETCONF_HOST_PIN"), password=System.getenv("NETCONF_PASSWORD");
        if(pin==null||password==null||password.isEmpty()) throw new IllegalStateException("Missing SSH settings");
        try(SshClient client=SshClient.setUpDefaultClient()){
            client.setServerKeyVerifier((session,addr,key)->Arrays.asList(pin.split(",")).contains(KeyUtils.getFingerPrint(key)));
            client.start();
            try(ClientSession s=client.connect("yashwanth-s","127.0.0.1",2222).verify(5000L).getSession()){
                s.addPasswordIdentity(password);
                s.auth().verify(6000L);
                try(ClientChannel c=s.createSubsystemChannel("netconf")){
                    c.setErr(OutputStream.nullOutputStream());
                    c.open().verify(5000L);
                    var timer=Executors.newSingleThreadScheduledExecutor();
                    timer.schedule(()->{c.close(true);},25,TimeUnit.SECONDS);
                    try{
                        Wire w=new Wire(c);
                        w.hello();
                        var value=transact(w,op,r);
                        w.ok("<close-session/>");
                        return value;
                    }finally{timer.shutdownNow();}
                }
            }
        }
    }
}
