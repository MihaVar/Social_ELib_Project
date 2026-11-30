package org.mvar.social_elib_project.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@Service
public class TextExtractorService {

    private static final int MAX_CHARS = 30_000;

    public String extractText(MultipartFile pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf.getBytes())) {
            if (document.isEncrypted()) {
                throw new IllegalArgumentException("Encrypted PDF is not supported for AI analysis");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            String text = stripper.getText(document);
            if (text == null) {
                return "";
            }
            String normalized = text.replaceAll("\\s+", " ").trim();
            return normalized.length() > MAX_CHARS
                    ? normalized.substring(0, MAX_CHARS)
                    : normalized;
        }
    }
}
