package br.com.zyven.implantacao.infrastructure;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ArquivoImplantacaoStore {
    private final Path diretorio;

    public ArquivoImplantacaoStore(@Value("${zyven.anexos.diretorio}") String diretorio) {
        this.diretorio = Path.of(diretorio).toAbsolutePath().normalize();
    }

    public record ArquivoGravado(UUID chave, String sha256) { }

    public ArquivoGravado gravar(UUID chave, byte[] conteudo) {
        try {
            Files.createDirectories(diretorio);
            try {
                Files.setPosixFilePermissions(diretorio, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
            } catch (UnsupportedOperationException ignored) {
                // Filesystems sem permissões POSIX dependem do isolamento do volume.
            }
            Path caminho = caminho(chave);
            Files.write(caminho, conteudo, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            try {
                Files.setPosixFilePermissions(caminho, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException ignored) {
                // Filesystems sem permissões POSIX usam o isolamento do diretório.
            }
            return new ArquivoGravado(chave, resumo(conteudo));
        } catch (IOException erro) {
            throw new IllegalStateException("Não foi possível armazenar o anexo", erro);
        }
    }

    public byte[] ler(UUID chave, String sha256) {
        try {
            byte[] conteudo = Files.readAllBytes(caminho(chave));
            if (!MessageDigest.isEqual(resumo(conteudo).getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                    sha256.getBytes(java.nio.charset.StandardCharsets.US_ASCII)))
                throw new IllegalStateException("A integridade do anexo não confere");
            return conteudo;
        } catch (IOException erro) {
            throw new IllegalStateException("Anexo indisponível no armazenamento", erro);
        }
    }

    private Path caminho(UUID chave) {
        return diretorio.resolve(chave.toString() + ".bin");
    }

    private String resumo(byte[] conteudo) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(conteudo));
        } catch (NoSuchAlgorithmException erro) {
            throw new IllegalStateException("SHA-256 indisponível", erro);
        }
    }
}
