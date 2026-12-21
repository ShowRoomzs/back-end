package showroomz.api.common.proposal.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.Map;

/** 회신 QR(61 설계서 8-2) — 렌더러가 외부 요청을 막으므로 서버가 SVG 로 그려 문서에 넣는다. 한 칸 = 1 단위(견본 모양). */
public final class ProposalQrSvg {

    private ProposalQrSvg() {
    }

    public static String of(String text, int sizePx) {
        try {
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0,
                    Map.of(EncodeHintType.MARGIN, 2, EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                            EncodeHintType.CHARACTER_SET, "UTF-8"));
            int w = m.getWidth();
            int h = m.getHeight();
            StringBuilder path = new StringBuilder();
            for (int y = 0; y < h; y++) {
                int x = 0;
                while (x < w) {
                    if (!m.get(x, y)) {
                        x++;
                        continue;
                    }
                    int run = x;
                    while (run < w && m.get(run, y)) {
                        run++;
                    }
                    path.append('M').append(x).append(' ').append(y).append('h').append(run - x).append("v1h-").append(run - x).append('z');
                    x = run;
                }
            }
            return "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + sizePx + "\" height=\"" + sizePx + "\" viewBox=\"0 0 " + w + " "
                    + h + "\" shape-rendering=\"crispEdges\"><rect width=\"100%\" height=\"100%\" fill=\"#fff\"/><path fill=\"#1a1b1f\" d=\""
                    + path + "\"/></svg>";
        } catch (WriterException e) {
            throw new IllegalStateException("QR 생성 실패", e);
        }
    }
}
