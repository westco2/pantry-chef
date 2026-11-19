package dev.seomyeongin.pantry.receipt;

import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.job.AiJobHandler;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 영수증 사진을 로컬 디스크에 둔다. 파일 이름은 서버가 만든 UUID라 사용자가 경로를 정할 수 없다.
 * 저장 폴더(uploads/)는 git에 올리지 않는다.
 */
@Component
public class ReceiptImageStore {

    private final Path root;

    public ReceiptImageStore(@Value("${pantry.upload-dir:uploads}") String uploadDir) {
        this.root = Path.of(uploadDir).toAbsolutePath().normalize();
    }

    /** @return root 기준 상대 경로 */
    public String save(Long householdId, byte[] image) {
        String ext = detectExtension(image);
        String relative = "receipts/" + householdId + "/" + UUID.randomUUID() + "." + ext;
        Path target = root.resolve(relative);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, image);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return relative;
    }

    /** 원본 사진. 지워졌거나 저장 폴더를 옮겼으면 다시 해도 소용없으므로 바로 실패시킨다. */
    public byte[] read(String relativePath) {
        try {
            return Files.readAllBytes(resolve(relativePath));
        } catch (java.nio.file.NoSuchFileException e) {
            throw new AiJobHandler.JobRejectedException(MISSING_MESSAGE);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static final String MISSING_MESSAGE = "원본 사진을 찾을 수 없어 다시 읽을 수 없어요";

    public boolean exists(String relativePath) {
        return Files.isRegularFile(resolve(relativePath));
    }

    public void deleteQuietly(String relativePath) {
        try {
            Files.deleteIfExists(resolve(relativePath));
        } catch (IOException ignored) {
            // 남아도 다음 정리 때 지우면 된다
        }
    }

    private Path resolve(String relativePath) {
        Path p = root.resolve(relativePath).normalize();
        if (!p.startsWith(root)) throw new IllegalArgumentException("저장 폴더 밖 경로");
        return p;
    }

    /** 확장자나 Content-Type은 믿지 않고 파일 앞부분(매직 넘버)으로 판단한다. Ollama가 읽는 JPEG · PNG만. */
    static String detectExtension(byte[] b) {
        if (b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "jpg";
        if (b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "png";
        throw ApiException.badRequest("UNSUPPORTED_IMAGE", "JPEG나 PNG 사진만 올릴 수 있어요");
    }
}
