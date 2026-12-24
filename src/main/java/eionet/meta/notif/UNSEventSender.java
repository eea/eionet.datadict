/*
 * Created on 26.04.2006
 *
 * To change the template for this generated file go to
 * Window&gt;Preferences&gt;Java&gt;Code Generation&gt;Code and Comments
 */
package eionet.meta.notif;

import eionet.meta.DDRuntimeException;
import eionet.meta.DataElement;
import eionet.meta.Dataset;
import eionet.meta.notif.util.RDFTriple;
import eionet.meta.notif.util.XmlRpcCallThread;
import eionet.util.Props;
import eionet.util.PropsIF;
import eionet.util.Util;
import org.apache.commons.codec.binary.Hex;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.HttpStatus;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpRequestBase;
import org.apache.http.client.utils.URIBuilder;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.xmlrpc.XmlRpcClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.net.MalformedURLException;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.Enumeration;
import java.util.Hashtable;
import java.util.Vector;

/**
 * @author jaanus
 */
public class UNSEventSender {

    /** */
    private static final Logger LOGGER = LoggerFactory.getLogger(UNSEventSender.class);

    /** */
    public static final String PROP_UNS_EVENTS_NAMESPACE = "uns.events-namespace";
    public static final String PROP_UNS_USER_PREDICATE = "uns.user.predicate";
    public static final String PROP_UNS_DEFINITION_URL_PREDICATE = "uns.definition-url.predicate";
    public static final String PROP_UNS_DEFINITION_STATUS_PREDICATE = "uns.definition-status.predicate";

    /**
     * Default constructor.
     */
    public UNSEventSender() {
        // Currently does nothing.
    }

    /**
     *
     * @param elm
     * @param eventType
     * @param user
     */
    public void definitionChanged(DataElement elm, String eventType, String user) {

        if (elm == null || eventType == null) {
            return;
        }

        String elmIdfier = elm.getIdentifier();
        String elmURL = elm.getReferenceURL();
        String elmStatus = elm.getStatus();
        boolean isCommon = elm.getNamespace() == null || elm.getNamespace().getID() == null;
        if (elmIdfier == null && elmURL == null) {
            return;
        }

        Hashtable predicateObjects = new Hashtable();
        Vector objects = null;

        if (elmIdfier != null) {
            objects = new Vector();
            objects.add(elmIdfier);
            predicateObjects.put(Props.getProperty(Subscriber.PROP_UNS_COMMONELEM_PREDICATE), objects);
        }

        if (elmURL != null) {
            objects = new Vector();
            objects.add(elmURL);
            predicateObjects.put(Props.getProperty(PROP_UNS_DEFINITION_URL_PREDICATE), objects);
        }

        if (isCommon && elmStatus != null) {
            objects = new Vector();
            objects.add(elmStatus);
            predicateObjects.put(Props.getProperty(PROP_UNS_DEFINITION_STATUS_PREDICATE), objects);
        }

        if (user != null) {
            objects = new Vector();
            objects.add(user);
            predicateObjects.put(Props.getProperty(PROP_UNS_USER_PREDICATE), objects);
        }

        objects = new Vector();
        objects.add(eventType);
        predicateObjects.put(Props.getProperty(Subscriber.PROP_UNS_EVENTTYPE_PREDICATE), objects);

        objects = new Vector();
        StringBuffer buf = new StringBuffer("DD ");
        buf.append(eventType);
        if (elmIdfier != null) {
            buf.append(" ").append(elmIdfier);
        }
        objects.add(buf.toString());
        predicateObjects.put(Props.getProperty(PropsIF.OUTSERV_PRED_TITLE), objects);

        sendEvent(predicateObjects, user);
    }

    /**
     *
     * @param dst
     * @param eventType
     * @param user
     */
    public void definitionChanged(Dataset dst, String eventType, String user) {

        if (dst == null || eventType == null) {
            return;
        }

        String dstIdfier = dst.getIdentifier();
        String dstURL = dst.getReferenceURL();
        String dstStatus = dst.getStatus();
        if (dstIdfier == null && dstURL == null) {
            return;
        }

        Hashtable predicateObjects = new Hashtable();
        Vector objects = null;

        if (dstIdfier != null) {
            objects = new Vector();
            objects.add(dstIdfier);
            predicateObjects.put(Props.getProperty(Subscriber.PROP_UNS_DATASET_PREDICATE), objects);
        }

        if (dstURL != null) {
            objects = new Vector();
            objects.add(dstURL);
            predicateObjects.put(Props.getProperty(PROP_UNS_DEFINITION_URL_PREDICATE), objects);
        }

        if (dstStatus != null) {
            objects = new Vector();
            objects.add(dstStatus);
            predicateObjects.put(Props.getProperty(PROP_UNS_DEFINITION_STATUS_PREDICATE), objects);
        }

        if (user != null) {
            objects = new Vector();
            objects.add(user);
            predicateObjects.put(Props.getProperty(PROP_UNS_USER_PREDICATE), objects);
        }

        objects = new Vector();
        objects.add(eventType);
        predicateObjects.put(Props.getProperty(Subscriber.PROP_UNS_EVENTTYPE_PREDICATE), objects);

        objects = new Vector();
        StringBuffer buf = new StringBuffer("DD ");
        buf.append(eventType);
        if (dstIdfier != null) {
            buf.append(" ").append(dstIdfier);
        }
        objects.add(buf.toString());
        predicateObjects.put(Props.getProperty(PropsIF.OUTSERV_PRED_TITLE), objects);

        sendEvent(predicateObjects, user);
    }

    /**
     * @param siteCodeAddedNotif
     * @param user
     */
    public void siteCodesAdded(SiteCodeAddedNotification siteCodeAddedNotif, String user) {

        if (siteCodeAddedNotif == null) {
            return;
        }
        Hashtable predicateObjects = new Hashtable();
        Vector objects = new Vector();

        // TODO convert siteCodeAddedNotif object to XML - RPC equest.
        predicateObjects.put(Props.getProperty(PropsIF.OUTSERV_PRED_TITLE), objects);

        // FIXME
        // sendEvent(predicateObjects, user);
    }

    /**
     *
     * @param siteCodeAllocatedNotif
     * @param user
     */
    public void siteCodesAllocated(SiteCodeAllocationNotification siteCodeAllocatedNotif, String user) {

        if (siteCodeAllocatedNotif == null) {
            return;
        }
        Hashtable predicateObjects = new Hashtable();
        Vector objects = new Vector();

        // TODO convert siteCodeAllocatedNotif object to XML - RPC equest.
        predicateObjects.put(Props.getProperty(PropsIF.OUTSERV_PRED_TITLE), objects);

        // FIXME
        // sendEvent(predicateObjects, user);
    }

    /**
     *
     * @param predicateObjects
     * @param eventIDTrailer
     */
    protected void sendEvent(Hashtable predicateObjects, String eventIDTrailer) {

        if (predicateObjects == null || predicateObjects.size() == 0) {
            return;
        }

        Vector rdfTriples = prepareTriples(predicateObjects, eventIDTrailer);
        logTriples(rdfTriples);
       // makeCall(rdfTriples);
        makeRestCall(rdfTriples);
    }

    /**
     *
     * @param predicateObjects
     * @param eventIDTrailer
     * @return
     */
    protected Vector prepareTriples(Hashtable predicateObjects, String eventIDTrailer) {

        Vector rdfTriples = new Vector();
        RDFTriple rdfTriple = new RDFTriple();
        String eventID = String.valueOf(System.currentTimeMillis());
        if (eventIDTrailer != null) {
            eventID = eventID + eventIDTrailer;
        }

        try {
            String digest = Util.digestHexDec(eventID, "MD5");
            if (digest != null && digest.length() > 0) {
                eventID = digest;
            }
        } catch (GeneralSecurityException e) {
            throw new DDRuntimeException("Error generating an MD5 hash", e);
        }

        eventID = Props.getProperty(PROP_UNS_EVENTS_NAMESPACE) + eventID;

        rdfTriple.setSubject(eventID);
        rdfTriple.setPredicate(Props.getProperty(PropsIF.PREDICATE_RDF_TYPE));
        rdfTriple.setObject("Data Dictionary event");
        rdfTriples.add(rdfTriple.toVector());

        Enumeration predicates = predicateObjects.keys();
        while (predicates.hasMoreElements()) {
            String predicate = (String) predicates.nextElement();
            Vector objects = (Vector) predicateObjects.get(predicate);
            for (int i = 0; objects != null && i < objects.size(); i++) {
                String object = (String) objects.get(i);

                rdfTriple = new RDFTriple();
                rdfTriple.setSubject(eventID);
                rdfTriple.setPredicate(predicate);
                rdfTriple.setObject(object);
                rdfTriples.add(rdfTriple.toVector());
            }
        }
        return rdfTriples;
    }

    /**
     *
     * @param rdfTriples
     */
    //TODO The following method will be removed
    protected void makeCall(Object rdfTriples) {

        if (isSendingDisabled()) {
            return;
        }

        // get server URL, channel name and function-name from configuration
        String serverURL = Props.getProperty(Subscriber.PROP_UNS_XMLRPC_SERVER_URL);
        String channelName = Props.getProperty(Subscriber.PROP_UNS_CHANNEL_NAME);
        String functionName = Props.getProperty(Subscriber.PROP_UNS_SEND_NOTIFICATION_FUNC);
        String userName = Props.getProperty(Subscriber.PROP_UNS_USERNAME);
        String password = Props.getProperty(Subscriber.PROP_UNS_PASSWORD);

        try {
            // instantiate XML-RPC client object, set username/password from configuration
            XmlRpcClient client = newXmlRpcClient(serverURL);
            client.setBasicAuthentication(userName, password);

            // prepare call parameters
            Vector params = new Vector();
            params.add(channelName);
            params.add(rdfTriples);

            // perform the call
            XmlRpcCallThread.execute(client, functionName, params);
        } catch (IOException e) {
            LOGGER.error("Sending UNS notification failed: " + e.toString(), e);
        }
    }

    protected void makeRestCall(Object rdfTriples) {
        try {
            if (isSendingDisabled()) {
                return;
            }

            String channelName = Props.getProperty(Subscriber.PROP_UNS_CHANNEL_NAME);
            String userName = Props.getProperty(PropsIF.UNS_REST_USERNAME);
            String password = Props.getProperty(PropsIF.UNS_REST_PASSWORD);

            String url = Props.getProperty(PropsIF.UNS_URL) + Props.getProperty(PropsIF.UNS_SEND_NOTIFICATION_METHOD) + channelName;
            HttpGet request = new HttpGet(url);

            // serialize triples
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            new ObjectOutputStream(out).writeObject(rdfTriples);

            // your string
            String rdfTriplesStr = new String(Hex.encodeHex(out.toByteArray()));

            URI uri = new URIBuilder(request.getURI())
                    .addParameter("triples", rdfTriplesStr)
                    .build();

            ((HttpRequestBase) request).setURI(uri);

            String usernamePassword = userName + ":" + password;
            byte[] encoding = Base64.getEncoder().encode(usernamePassword.getBytes());
            request.addHeader("Authorization", "Basic " + new String(encoding));

            try (CloseableHttpClient httpClient = HttpClients.createDefault();
                 CloseableHttpResponse response = httpClient.execute(request)) {

                if(response.getStatusLine().getStatusCode() != HttpStatus.SC_OK){
                    String errorMsg = "Received status code " + response.getStatusLine().getStatusCode();
                    throw new Exception(errorMsg);
                }
            }
            catch (Exception e) {
                throw (e);
            }

        }
        catch(Exception e){
            LOGGER.error("Could not send notification to uns: " + e.getMessage());
        }
    }

    /**
     * @return the configured UNS channel name, or null/blank if none is configured.
     */
    protected String getChannelName() {
        return Props.getProperty(Subscriber.PROP_UNS_CHANNEL_NAME);
    }

    /**
     *
     * @return
     */
    protected boolean isSendingDisabled() {

        // Notifications are switched off entirely when no UNS channel name has been configured.
        if (StringUtils.isBlank(getChannelName())) {
            return true;
        }

        String isDisabledStr = Props.getProperty(Subscriber.PROP_UNS_DISABLED);
        boolean isWindows = File.separatorChar == '\\';
        if (isWindows) {
            boolean isEnabled = StringUtils.isNotBlank(isDisabledStr) && isDisabledStr.trim().equals("false");
            return !isEnabled;
        } else {
            boolean result = BooleanUtils.toBoolean(isDisabledStr);
            return result;
        }
    }

    /**
     *
     * @param serverURL
     * @return
     * @throws MalformedURLException
     */
    protected XmlRpcClient newXmlRpcClient(String serverURL) throws MalformedURLException {
        return new XmlRpcClient(serverURL);
    }

    /**
     *
     * @param triples
     */
    private void logTriples(Vector triples) {

        if (triples != null) {

            int noOfTriples = triples.size();
            for (int i = 0; i < noOfTriples; i++) {

                Vector triple = (Vector) triples.get(i);
                if (triple != null) {

                    int tripleSize = triple.size();
                    if (tripleSize > 0) {

                        StringBuilder sb = new StringBuilder();
                        for (int j = 0; j < tripleSize; j++) {

                            if (j > 0) {
                                sb.append(" | ");
                            }
                            sb.append(triple.get(j));
                        }
                        LOGGER.debug(sb.toString());
                    }
                }
            }
        }
    }
}
