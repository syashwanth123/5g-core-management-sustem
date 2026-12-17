package com.yashwanth.nfmgmt.model;

public class Subscriber {

    private String imsi;
    private String msisdn;
    private String imeisv;

    private String k;
    private String opc;
    private String amf;

    private String dnn;
    private Integer sst;

    private Integer qosIndex;
    private Integer arpPriority;

    private Long downlinkAmbr;
    private Long uplinkAmbr;

    public Subscriber() {
    }

    public String getImsi() {
        return imsi;
    }

    public void setImsi(String imsi) {
        this.imsi = imsi;
    }

    public String getMsisdn() {
        return msisdn;
    }

    public void setMsisdn(String msisdn) {
        this.msisdn = msisdn;
    }

    public String getImeisv() {
        return imeisv;
    }

    public void setImeisv(String imeisv) {
        this.imeisv = imeisv;
    }

    public String getK() {
        return k;
    }

    public void setK(String k) {
        this.k = k;
    }

    public String getOpc() {
        return opc;
    }

    public void setOpc(String opc) {
        this.opc = opc;
    }

    public String getAmf() {
        return amf;
    }

    public void setAmf(String amf) {
        this.amf = amf;
    }

    public String getDnn() {
        return dnn;
    }

    public void setDnn(String dnn) {
        this.dnn = dnn;
    }

    public Integer getSst() {
        return sst;
    }

    public void setSst(Integer sst) {
        this.sst = sst;
    }

    public Integer getQosIndex() {
        return qosIndex;
    }

    public void setQosIndex(Integer qosIndex) {
        this.qosIndex = qosIndex;
    }

    public Integer getArpPriority() {
        return arpPriority;
    }

    public void setArpPriority(Integer arpPriority) {
        this.arpPriority = arpPriority;
    }

    public Long getDownlinkAmbr() {
        return downlinkAmbr;
    }

    public void setDownlinkAmbr(Long downlinkAmbr) {
        this.downlinkAmbr = downlinkAmbr;
    }

    public Long getUplinkAmbr() {
        return uplinkAmbr;
    }

    public void setUplinkAmbr(Long uplinkAmbr) {
        this.uplinkAmbr = uplinkAmbr;
    }
}
