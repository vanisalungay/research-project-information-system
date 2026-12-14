package com.rpis.backend.service;

import com.rpis.backend.dto.CertificationResponse;
import com.rpis.backend.model.Certification;
import com.rpis.backend.model.EndorsementRequest;
import com.rpis.backend.model.UserRoles;
import com.rpis.backend.repository.CertificationRepository;
import com.rpis.backend.repository.EndorsementRequestRepository;
import com.rpis.backend.storage.UploadStorage;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * An entry is created automatically when a Dean issues an endorsement letter, owned by the
 * recipient Proponent. Keyed by endorsement request, so a retried or concurrent approval
 * reuses the existing entry instead of adding a second one.
 */
@Service
@RequiredArgsConstructor
public class CertificationService {

    public static final String LABEL_ENDORSEMENT_LETTER = "Endorsement Letter";

    private final CertificationRepository certificationRepository;
    private final EndorsementRequestRepository endorsementRequestRepository;
    private final UploadStorage uploadStorage;

    public List<CertificationResponse> listForProponent(Long proponentId) {
        return certificationRepository.findByProponentIdOrderByCreatedAtDesc(proponentId).stream()
                .map(this::toResponse)
                .toList();
    }

    /** Called inside the approval transaction after the PDF is written. */
    @Transactional
    public Certification issueEndorsementLetter(EndorsementRequest request) {
        return certificationRepository.findByEndorsementRequestId(request.getId())
                .orElseGet(() -> certificationRepository.save(buildEntry(request)));
    }

    private Certification buildEntry(EndorsementRequest request) {
        Certification certification = new Certification();
        certification.setProponent(request.getProponent());
        certification.setEndorsementRequestId(request.getId());
        certification.setProposalId(request.getProposalId());
        certification.setDocumentType(Certification.DOCUMENT_TYPE_ENDORSEMENT_LETTER);
        certification.setTitle("Endorsement Letter - " + request.getProjectTitle());
        certification.setFileName(request.getLetterFileName());
        certification.setFilePath(request.getLetterFilePath());
        certification.setEndorsementDate(request.getEndorsementDate());
        certification.setIssuingDeanName(request.getDecidedByName());
        certification.setStatus(Certification.STATUS_ISSUED);
        return certification;
    }

    /** Only the owning Proponent, the issuing Dean, and RPS staff/admin roles may read it. */
    public Certification requireReadable(Long certificationId, Long requesterId,
            String requesterRole) {
        Certification certification = certificationRepository.findById(certificationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Certification not found."));

        Long ownerId = certification.getProponent() != null
                ? certification.getProponent().getId()
                : null;
        boolean owner = ownerId != null && ownerId.equals(requesterId);
        boolean staff = UserRoles.RPS_ADMIN.equalsIgnoreCase(requesterRole)
                || UserRoles.RPS_STAFF.equalsIgnoreCase(requesterRole);
        boolean issuingDean = false;
        if (certification.getEndorsementRequestId() != null) {
            issuingDean = isIssuingDean(certification.getEndorsementRequestId(), requesterId,
                    requesterRole);
        }
        if (!owner && !staff && !issuingDean) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are not authorized to access this certification document.");
        }
        return certification;
    }

    private boolean isIssuingDean(Long endorsementRequestId, Long requesterId, String requesterRole) {
        if (!UserRoles.DEAN.equalsIgnoreCase(requesterRole)) {
            return false;
        }
        return endorsementRequestRepository.findById(endorsementRequestId)
                .map(EndorsementRequest::getDecidedByUserId)
                .filter(requesterId::equals)
                .isPresent();
    }

    public CertificationResponse toResponse(Certification certification) {
        CertificationResponse response = new CertificationResponse();
        response.setId(certification.getId());
        response.setDocumentType(certification.getDocumentType());
        response.setDocumentTypeLabel(labelOf(certification.getDocumentType()));
        response.setTitle(certification.getTitle());
        response.setFileName(certification.getFileName());
        response.setEndorsementDate(certification.getEndorsementDate());
        response.setIssuingDeanName(certification.getIssuingDeanName());
        response.setStatus(certification.getStatus());
        response.setCreatedAt(certification.getCreatedAt());
        response.setEndorsementRequestId(certification.getEndorsementRequestId());
        response.setProposalId(certification.getProposalId());
        response.setDocumentAvailable(resolveStoredFile(certification) != null);
        return response;
    }

    private static String labelOf(String documentType) {
        if (Certification.DOCUMENT_TYPE_ENDORSEMENT_LETTER.equals(documentType)) {
            return LABEL_ENDORSEMENT_LETTER;
        }
        return documentType == null ? "Document" : documentType;
    }

    public StoredDocument loadDocument(Certification certification) {
        UploadStorage.StoredUpload stored = resolveStoredFile(certification);
        if (stored == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "The stored certification document is no longer available.");
        }
        String fileName = certification.getFileName();
        if (fileName == null || fileName.isBlank()) {
            fileName = stored.fileName();
        }
        return new StoredDocument(stored, fileName);
    }

    /** The storage layer resolves the value inside its own root, so a corrupted path is contained. */
    private UploadStorage.StoredUpload resolveStoredFile(Certification certification) {
        String stored = certification.getFilePath();
        if (stored == null || stored.isBlank()) {
            return null;
        }
        return uploadStorage.open(stored).orElse(null);
    }

    public record StoredDocument(UploadStorage.StoredUpload stored, String fileName) {
    }

    /** Reuses the same row so a reissue never leaves two certifications for one endorsement. */
    @Transactional
    public void refreshDocument(EndorsementRequest request) {
        certificationRepository.findByEndorsementRequestId(request.getId())
                .ifPresent(certification -> {
                    certification.setFileName(request.getLetterFileName());
                    certification.setFilePath(request.getLetterFilePath());
                    certification.setEndorsementDate(request.getEndorsementDate());
                    certification.setIssuingDeanName(request.getDecidedByName());
                    certificationRepository.save(certification);
                });
    }

    @Transactional
    public void linkProposal(EndorsementRequest request) {
        certificationRepository.findByEndorsementRequestId(request.getId())
                .ifPresent(certification -> {
                    certification.setProposalId(request.getProposalId());
                    certificationRepository.save(certification);
                });
    }
}
