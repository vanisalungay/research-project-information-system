package com.rpis.backend.dto;

import com.rpis.backend.model.DocumentTemplateType;
import com.rpis.backend.model.DocumentTemplateVersion;
import lombok.Data;

import java.util.List;

/**
 * A managed template scope as the management and consumer screens see it: the active
 * version (if any) plus the readable metadata, never the file itself.
 *
 * <p>{@link #canManage} tells the frontend whether to offer Replace; the backend checks
 * the role again on the replacement endpoint, so hiding the button is a convenience and
 * not the access control.</p>
 */
@Data
public class DocumentTemplateResponse {

    private String type;
    private String typeLabel;
    private String templateName;
    private String ownerKey;
    private boolean systemDefault;
    private int versionCount;
    private boolean canManage;
    /**
     * True when the scope has an active version but its stored PDF cannot be found: the
     * scope is not empty, so the caller must see a file-retrieval error (with the
     * replacement action for a manager) rather than the "No active template" empty state.
     */
    private boolean activeFileMissing;
    private DocumentTemplateVersionResponse activeVersion;
    private List<DocumentTemplateVersionResponse> versions;

    public static DocumentTemplateResponse of(DocumentTemplateType type, String ownerKey,
            DocumentTemplateVersion active, int versionCount, boolean canManage) {
        DocumentTemplateResponse response = new DocumentTemplateResponse();
        response.type = type.getSlug();
        response.typeLabel = type.getLabel();
        response.ownerKey = ownerKey;
        response.versionCount = versionCount;
        response.canManage = canManage;
        if (active != null) {
            response.templateName = active.getTemplateName();
            response.systemDefault = active.isSystemDefault();
            response.activeVersion = DocumentTemplateVersionResponse.of(active);
        } else {
            response.templateName = type.getDefaultTemplateName();
            response.systemDefault = false;
        }
        return response;
    }
}
