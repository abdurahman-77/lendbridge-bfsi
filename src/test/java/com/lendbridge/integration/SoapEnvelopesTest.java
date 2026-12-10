package com.lendbridge.integration;

import com.lendbridge.adapter.out.bureau.SoapEnvelopes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SoapEnvelopesTest {

    @Test
    void buildsAndParsesReport() {
        String req = SoapEnvelopes.getCreditReportRequest("LB-1", "851234567V");
        assertThat(SoapEnvelopes.extract(req, "Nic")).isEqualTo("851234567V");
        SoapEnvelopes.ParsedReport r = SoapEnvelopes.parseCreditReportResponse(
                SoapEnvelopes.getCreditReportResponse("OK", 701, 3, "1200.50", true));
        assertThat(r.fault()).isNull();
        assertThat(r.score()).isEqualTo(701);
        assertThat(r.inArrears()).isTrue();
    }

    @Test
    void parsesFaults() {
        assertThat(SoapEnvelopes.parseCreditReportResponse(SoapEnvelopes.fault("Server", "down")).fault())
                .isEqualTo("soapenv:Server");
    }

    @Test
    void escapesInjectedXml() {
        String req = SoapEnvelopes.getCreditReportRequest("</b:Nic><x>", "851234567V");
        assertThat(req).doesNotContain("<x>").contains("&lt;x&gt;");
    }

    @Test
    void rejectsXxe() {
        String xxe = """
                <?xml version="1.0"?>
                <!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
                <soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/"
                  xmlns:b="urn:lendbridge:bureau:v1"><soapenv:Body><b:Nic>&xxe;</b:Nic></soapenv:Body></soapenv:Envelope>""";
        assertThatThrownBy(() -> SoapEnvelopes.extract(xxe, "Nic")).isInstanceOf(SoapEnvelopes.SoapParseException.class);
    }
}
