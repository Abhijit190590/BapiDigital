package com.bapidigital.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.*;

/** The owner's data-protection records: who data is shared with, things confirmed by hand, notice translations. */
@Data
@Document(collection = "dpdp_record")
public class DpdpRecord {
    @Id
    private String id = "main";
    private List<Processor> processors = new ArrayList<>();
    private Map<String, Confirmation> confirmations = new LinkedHashMap<>();
    /** Language code to the owner's text of the privacy notice; replaces the built-in text for that language. */
    private Map<String, String> translations = new LinkedHashMap<>();

    @Data
    public static class Processor {
        private String name;
        private String purpose;
        private String data;
        private String location;
        /** ALWAYS, ONLINE (paid orders), WHATSAPP (WhatsApp orders) or PAGE (loaded by the visitor's browser). */
        private String when = "ALWAYS";
        private boolean agreement;     // a contract with security terms is in place

        public static Processor of(String name, String purpose, String data, String when) {
            Processor p = new Processor();
            p.setName(name); p.setPurpose(purpose); p.setData(data); p.setWhen(when);
            return p;
        }
    }

    @Data
    public static class Confirmation {
        private String by;
        private LocalDateTime at = LocalDateTime.now();
    }
}
