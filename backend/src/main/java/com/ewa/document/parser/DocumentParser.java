package com.ewa.document.parser;

import java.nio.file.Path;
import java.util.Set;

public interface DocumentParser {

    Set<String> supportedExtensions();

    ParsedDocumentResult parse(Path filePath, String originalFilename);
}
