package showroomz.api.seller.auth.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.seller.auth.DTO.SellerPasswordConfirmDto;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.member.seller.entity.SellerPasswordConfirmation;
import showroomz.domain.member.seller.repository.SellerPasswordConfirmationRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 비밀번호 다시 확인(68 계획 3-3 · 요청서 AI-32 ② · AI-35) — 주민등록번호가 든 파일(원천세 신고 자료 엑셀 · 원천징수영수증)을 받기 전에.
 *
 * <p>맞으면 5분짜리 토큰을 주고(해시만 저장), 틀리면 400 · 5번 연속 틀리면 10분 429. 틀린 횟수는 오류를 던져도 남아야 하므로
 * {@code noRollbackFor} 로 커밋한다.
 */
@Service
@RequiredArgsConstructor
public class SellerPasswordConfirmService {

    public static final String HEADER = "X-Password-Confirm-Token";
    static final int TOKEN_MINUTES = 5;
    static final int LOCK_MINUTES = 10;

    private static final SecureRandom RANDOM = new SecureRandom();

    private final SellerRepository sellerRepository;
    private final SellerPasswordConfirmationRepository confirmations;
    private final PasswordEncoder passwordEncoder;

    @Transactional(noRollbackFor = BusinessException.class)
    public SellerPasswordConfirmDto.Response confirm(String sellerEmail, String password) {
        Seller seller = seller(sellerEmail);
        LocalDateTime now = LocalDateTime.now();
        SellerPasswordConfirmation confirmation = confirmations.findById(seller.getId())
                .orElseGet(() -> confirmations.save(SellerPasswordConfirmation.of(seller.getId(), now)));
        if (confirmation.isLocked(now)) {
            throw new BusinessException(ErrorCode.SELLER_PASSWORD_CONFIRM_LOCKED);
        }
        if (password == null || !passwordEncoder.matches(password, seller.getPassword())) {
            boolean locked = confirmation.fail(now, LOCK_MINUTES);
            throw new BusinessException(locked ? ErrorCode.SELLER_PASSWORD_CONFIRM_LOCKED
                    : ErrorCode.SELLER_PASSWORD_CONFIRM_MISMATCH);
        }
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        LocalDateTime expiresAt = now.plusMinutes(TOKEN_MINUTES);
        confirmation.issue(hash(token), expiresAt, now);
        return new SellerPasswordConfirmDto.Response(token, expiresAt);
    }

    /** 토큰 검사 — 없거나 지났으면 403 {@code SELLER_PASSWORD_CONFIRM_REQUIRED}. 확인한 판매자를 돌려준다. */
    @Transactional(readOnly = true)
    public Seller requireConfirmed(String sellerEmail, String token) {
        Seller seller = seller(sellerEmail);
        if (token == null || token.isBlank()) {
            throw new BusinessException(ErrorCode.SELLER_PASSWORD_CONFIRM_REQUIRED);
        }
        boolean ok = confirmations.findById(seller.getId())
                .map(c -> c.accepts(hash(token.strip()), LocalDateTime.now()))
                .orElse(false);
        if (!ok) {
            throw new BusinessException(ErrorCode.SELLER_PASSWORD_CONFIRM_REQUIRED);
        }
        return seller;
    }

    private Seller seller(String sellerEmail) {
        return sellerRepository.findByEmail(sellerEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.SELLER_NOT_FOUND));
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
