package showroomz.domain.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.proposal.entity.ProposalLinkVisitor;
import showroomz.domain.proposal.repository.ProposalLinkVisitorRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/** 제안 링크를 연 브라우저 세기(69 계획 3-6) — 쿠키의 임의 값은 해시로만 저장한다. */
@Service
@RequiredArgsConstructor
@Transactional
public class ProposalLinkVisitors {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int TOKEN_BYTES = 24;

    private final ProposalLinkVisitorRepository repository;

    public static String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public void open(Long proposalId, String token, LocalDateTime now) {
        repository.insertIfAbsent(proposalId, hash(token), now);
    }

    /** 두 번 눌러도 1. 이미 연락처를 남긴 브라우저는 거절로 세지 않는다. */
    public void decline(Long proposalId, String token, LocalDateTime now) {
        String hash = hash(token);
        repository.insertIfAbsent(proposalId, hash, now);
        repository.markDeclined(proposalId, hash, now);
    }

    public void clearDeclined(Long proposalId, String token) {
        if (token != null) {
            repository.clearDeclined(proposalId, hash(token));
        }
    }

    public void contactLeft(Long proposalId, String token, Long contactId, LocalDateTime now) {
        String hash = hash(token);
        repository.insertIfAbsent(proposalId, hash, now);
        repository.markContactLeft(proposalId, hash, contactId, now);
    }

    @Transactional(readOnly = true)
    public Optional<ProposalLinkVisitor> find(Long proposalId, String token) {
        return token == null ? Optional.empty() : repository.findByProposalIdAndVisitorHash(proposalId, hash(token));
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
