package com.ewa.document.parser;

import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class DocumentParserRegistry {

    private final Map<String, DocumentParser> parserByExt = new HashMap<>();

    public DocumentParserRegistry(List<DocumentParser> parsers) {
        for (DocumentParser parser : parsers) {
            for (String ext : parser.supportedExtensions()) {
                parserByExt.put(ext.toLowerCase(), parser);
            }
        }
    }

    public ParsedDocumentResult parse(Path filePath, String originalFilename, String extension) {
        String normalized = extension == null ? "" : extension.toLowerCase();
        DocumentParser parser = parserByExt.get(normalized);
        if (parser == null) {
            return ParsedDocumentResult.corrupted(
                    "Unsupported file extension for parser: " + normalized,
                    Map.of("extension", normalized)
            );
        }
        return parser.parse(filePath, originalFilename);
    }
}
