package eionet.meta.web.action;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.Assert;
import org.junit.Test;

/**
 * VG-030: the vocabulary set identifier ({@code folderName}) is user input. A page must not print it as plain text
 * in the HTML body: it goes through {@code c:out}. The datadict tests do not render JSP pages, so this checks the
 * page sources.
 */
public class VocabularySetIdentifierJspTest {

    /** The EL expression stands alone as body text, which is how the identifier was printed unescaped. */
    private static final Pattern BODY_TEXT = Pattern.compile(
            "(>|^)\\s*\\$\\{[^}]*folderName[^}]*\\}\\s*(<|$)");

    @Test
    public void setIdentifierIsNeverPrintedAsRawBodyText() throws IOException {
        Path webapp = Paths.get("src", "main", "webapp");
        Assert.assertTrue("run the tests from the module folder", new File(webapp.toString()).isDirectory());

        List<String> violations = new ArrayList<String>();
        try (Stream<Path> files = Files.walk(webapp)) {
            for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".jsp")
                    || p.toString().endsWith(".tag"))::iterator) {
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i);
                    if (!line.contains("c:out") && BODY_TEXT.matcher(line).find()) {
                        violations.add(webapp.relativize(file) + ":" + (i + 1) + " " + line.trim());
                    }
                }
            }
        }

        Assert.assertTrue("the vocabulary set identifier is printed without c:out in:\n" + String.join("\n", violations),
                violations.isEmpty());
    }
}
