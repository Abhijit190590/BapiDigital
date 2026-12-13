package com.bapidigital.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * One published version of a legal policy. Versions are never edited or deleted:
 * publishing a change creates the next version, so what a customer accepted can always be shown.
 */
@Data
@Document(collection = "policies")
@CompoundIndex(name = "type_version", def = "{'type': 1, 'version': -1}", unique = true)
public class PolicyDocument {
    public static final java.util.List<String> TYPES =
            java.util.List.of("TERMS", "PRIVACY", "RETURNS", "SHIPPING", "CANCELLATION", "GRIEVANCE");

    @Id
    private String id;
    private String type;
    private int version;
    private String title;
    /** Plain text; blank lines separate paragraphs, lines starting with "## " are headings. */
    private String content;
    private String changeSummary;
    private LocalDateTime effectiveFrom;
    private LocalDateTime publishedAt = LocalDateTime.now();
    private String publishedBy;
    /** When true, logged-in customers are asked to accept this version again. */
    private boolean requiresReconsent;
}
