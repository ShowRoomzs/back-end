package showroomz.domain.contract.type;

/**
 * 어드민 계약 조치 큐 — SIGNATURE 는 서명 기한 하루 전부터 서명이 덜 저장된 계약(1226 AG-16 · 만료 확인 큐를 대신한다) · TERMINATION 은 처리 대기 해지 요청(1021 설계서 1-4).
 */
public enum AdminContractQueue { REVIEW, SIGNATURE, CONCLUSION, RESEND, TERMINATION }
