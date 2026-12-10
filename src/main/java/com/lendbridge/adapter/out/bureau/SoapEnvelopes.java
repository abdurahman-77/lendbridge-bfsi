package com.lendbridge.adapter.out.bureau;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;

/** SOAP 1.1 envelope building and XXE-hardened parsing for the bureau contract. */
public final class SoapEnvelopes {

    public static final String SOAP_NS = "http://schemas.xmlsoap.org/soap/envelope/";
    public static final String BUREAU_NS = "urn:lendbridge:bureau:v1";

    private SoapEnvelopes() {
    }

    public static String getCreditReportRequest(String reference, String nic) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <soapenv:Envelope xmlns:soapenv="%s" xmlns:b="%s">
                  <soapenv:Header/>
                  <soapenv:Body>
                    <b:GetCreditReportRequest>
                      <b:InquiryReference>%s</b:InquiryReference>
                      <b:Nic>%s</b:Nic>
                      <b:Purpose>NEW_FACILITY</b:Purpose>
                    </b:GetCreditReportRequest>
                  </soapenv:Body>
                </soapenv:Envelope>""".formatted(SOAP_NS, BUREAU_NS, escape(reference), escape(nic));
    }

    public static String getCreditReportResponse(String status, int score, int activeFacilities,
                                                 String totalOutstanding, boolean arrears) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <soapenv:Envelope xmlns:soapenv="%s" xmlns:b="%s">
                  <soapenv:Body>
                    <b:GetCreditReportResponse>
                      <b:Status>%s</b:Status>
                      <b:Score>%d</b:Score>
                      <b:ActiveFacilities>%d</b:ActiveFacilities>
                      <b:TotalOutstanding>%s</b:TotalOutstanding>
                      <b:InArrears>%s</b:InArrears>
                    </b:GetCreditReportResponse>
                  </soapenv:Body>
                </soapenv:Envelope>""".formatted(SOAP_NS, BUREAU_NS, escape(status), score, activeFacilities,
                escape(totalOutstanding), arrears);
    }

    public static String fault(String code, String message) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <soapenv:Envelope xmlns:soapenv="%s">
                  <soapenv:Body>
                    <soapenv:Fault>
                      <faultcode>soapenv:%s</faultcode>
                      <faultstring>%s</faultstring>
                    </soapenv:Fault>
                  </soapenv:Body>
                </soapenv:Envelope>""".formatted(SOAP_NS, escape(code), escape(message));
    }

    public record ParsedReport(String fault, String status, int score, int activeFacilities,
                               String totalOutstanding, boolean inArrears) {
    }

    public static ParsedReport parseCreditReportResponse(String xml) {
        Document doc = parse(xml);
        NodeList faults = doc.getElementsByTagNameNS(SOAP_NS, "Fault");
        if (faults.getLength() > 0) {
            Element f = (Element) faults.item(0);
            NodeList codes = f.getElementsByTagName("faultcode");
            String code = codes.getLength() > 0 ? codes.item(0).getTextContent().trim() : "soapenv:Server";
            return new ParsedReport(code, null, 0, 0, "0", false);
        }
        String status = text(doc, "Status");
        if ("NO_RECORD".equals(status)) {
            return new ParsedReport(null, status, 0, 0, "0", false);
        }
        try {
            return new ParsedReport(null, status, Integer.parseInt(text(doc, "Score")),
                    Integer.parseInt(text(doc, "ActiveFacilities")), text(doc, "TotalOutstanding"),
                    Boolean.parseBoolean(text(doc, "InArrears")));
        } catch (NumberFormatException e) {
            throw new SoapParseException("Invalid numeric field", e);
        }
    }

    public static String extract(String xml, String localName) {
        return text(parse(xml), localName);
    }

    private static String text(Document doc, String localName) {
        NodeList nodes = doc.getElementsByTagNameNS(BUREAU_NS, localName);
        if (nodes.getLength() == 0) {
            throw new SoapParseException("Missing element " + localName, null);
        }
        return nodes.item(0).getTextContent().trim();
    }

    /** Namespace-aware parser with DTDs and external entities disabled (prevents XXE). */
    static Document parse(String xml) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            DocumentBuilder b = f.newDocumentBuilder();
            b.setErrorHandler(null);
            return b.parse(new InputSource(new StringReader(xml)));
        } catch (Exception e) {
            throw new SoapParseException("Unparseable SOAP message", e);
        }
    }

    static String escape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    public static class SoapParseException extends RuntimeException {
        public SoapParseException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
