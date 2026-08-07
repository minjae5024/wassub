package com.sixmen.backend.agent.controller;

import com.sixmen.backend.global.exception.BusinessException;
import io.swagger.v3.oas.annotations.Operation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 설치 스크립트와 에이전트 바이너리를 인증 없이 서빙한다.
 *
 * <p>인증이 없는 이유: 아직 토큰을 받기 전 단계다. 스크립트/바이너리는 비밀이 아니고,
 * 실제 권한은 설치 시 주입되는 토큰에 있다.
 *
 * <p>경로가 {@code /api/} 아래인 이유: nginx가 {@code /api}만 백엔드로 프록시하고
 * 나머지({@code location /})는 Next.js로 보낸다. 루트에 두면 프론트에서 404가 난다.
 *
 * <p>파일을 jar에 넣지 않고 외부 경로에서 읽는 이유: 바이너리가 6~8MB라 jar에 담으면
 * 에이전트를 고칠 때마다 백엔드를 재빌드·재배포해야 한다. 볼륨으로 마운트한 경로에
 * scp로 올리면 백엔드는 그대로 둘 수 있다.
 */
@Slf4j
@RestController
@RequestMapping("/api/agents")
public class AgentDistributionController {

    private static final String BINARY_NAME = "ssafy-agent-linux-amd64";
    private static final String SCRIPT_NAME = "install.sh";

    @Value("${app.agent.dist-path}")
    private String distPath;

    @Operation(summary = "설치 스크립트 다운로드",
            description = "curl로 받아 sudo bash에 파이프하는 설치/삭제 스크립트.")
    @GetMapping(value = "/install.sh", produces = "text/plain;charset=UTF-8")
    public ResponseEntity<String> installScript() {
        Path path = Path.of(distPath).resolve(SCRIPT_NAME).normalize();
        if (!Files.isReadable(path)) {
            log.error("에이전트 배포 파일이 없습니다: {}", path);
            throw new BusinessException(HttpStatus.NOT_FOUND,
                    "에이전트 배포 파일을 찾을 수 없습니다. build.sh 실행 여부를 확인하세요.");
        }
        try {
            String content = Files.readString(path).replace("\r\n", "\n").replace("\r", "\n");
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("text/plain;charset=UTF-8"))
                    .body(content);
        } catch (IOException e) {
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "설치 스크립트를 읽을 수 없습니다.");
        }
    }

    @Operation(summary = "에이전트 바이너리 다운로드",
            description = "리눅스 amd64 단일 실행 파일.")
    @GetMapping("/binary")
    public ResponseEntity<Resource> binary() {
        return file(BINARY_NAME, MediaType.APPLICATION_OCTET_STREAM, true);
    }

    private ResponseEntity<Resource> file(String name, MediaType contentType, boolean attachment) {
        Path path = Path.of(distPath).resolve(name).normalize();
        if (!Files.isReadable(path)) {
            log.error("에이전트 배포 파일이 없습니다: {}", path);
            throw new BusinessException(HttpStatus.NOT_FOUND,
                    "에이전트 배포 파일을 찾을 수 없습니다. build.sh 실행 여부를 확인하세요.");
        }

        // Content-Length를 명시해 다운로드가 잘렸는지 클라이언트가 판별할 수 있게 한다.
        long length;
        try {
            length = Files.size(path);
        } catch (IOException e) {
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "에이전트 배포 파일을 읽을 수 없습니다.");
        }

        ResponseEntity.BodyBuilder builder = ResponseEntity.ok()
                .contentType(contentType)
                .contentLength(length);
        if (attachment) {
            builder.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"");
        }
        return builder.body(new FileSystemResource(path));
    }
}
