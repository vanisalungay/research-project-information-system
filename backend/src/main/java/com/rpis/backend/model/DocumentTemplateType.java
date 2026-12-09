package com.rpis.backend.model;

import java.util.Locale;

/**
 * The three templates managed dynamically by RPIS.
 *
 * <p>The {@link #slug} is the value used in the API path and in
 * {@code document_template_versions.template_type}; the label is what the management
 * screens display. The slug is deliberately decoupled from the enum name so a path can
 * never change when a class is renamed.
 */
public enum DocumentTemplateType {

    /** The Dean's blank endorsement letter template, owned per Dean. */
    DEAN_ENDORSEMENT("dean-endorsement", "Dean Endorsement Letter",
            "Dean Endorsement Letter Template"),

    /** The blank Line-Item Budget form the Proponent downloads and fills in. */
    LIB("lib", "Line-Item Budget", "Line-Item Budget Template"),

    /** The blank Special Order template the Chancellor's Office issues from. */
    SPECIAL_ORDER("special-order", "Special Order", "Special Order Template");

    private final String slug;
    private final String label;
    private final String defaultTemplateName;

    DocumentTemplateType(String slug, String label, String defaultTemplateName) {
        this.slug = slug;
        this.label = label;
        this.defaultTemplateName = defaultTemplateName;
    }

    public String getSlug() {
        return slug;
    }

    public String getLabel() {
        return label;
    }

    public String getDefaultTemplateName() {
        return defaultTemplateName;
    }

    /**
     * The storage folder for this type; a single path segment, never client supplied.
     * {@link com.rpis.backend.storage.LocalUploadStorage#store} keeps only the last
     * segment of a subdirectory, so this stays one segment on purpose.
     */
    public String getStorageFolder() {
        return "document-templates-" + slug;
    }

    /** True when each owner keeps its own template instead of one institutional copy. */
    public boolean isPerOwner() {
        return this == DEAN_ENDORSEMENT;
    }

    /**
     * Resolves the path segment used by the API. Accepts the canonical slug and, for
     * convenience, the enum name in any case; anything else is refused with a readable
     * message (never a raw enum failure).
     */
    public static DocumentTemplateType fromSlug(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("A template type is required.");
        }
        String normalized = value.trim();
        for (DocumentTemplateType type : values()) {
            if (type.slug.equalsIgnoreCase(normalized)
                    || type.name().equals(normalized.toUpperCase(Locale.ROOT))) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown document template type '" + value + "'.");
    }
}
