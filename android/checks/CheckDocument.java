import org.alfa.mobile.Document;
import org.alfa.mobile.ProjectZipKt;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.util.Base64;

// Host-only adapter. Each line is a type marker and the original Base64 bytes.
class CheckDocument {
    public static void main(String[] args) throws Exception {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        for (String line; (line = in.readLine()) != null;) {
            byte[] input = Base64.getDecoder().decode(line.substring(1));
            if (line.charAt(0) == 'Z') {
                var files = ProjectZipKt.readProject(new ByteArrayInputStream(input), (bytes, kind) -> null);
                System.out.println(Base64.getEncoder().encodeToString(ProjectZipKt.encodeProject(files, mark -> new byte[0])));
                continue;
            }
            String filename = line.charAt(0) == 'J' ? "داتا.json" : "داتا.csv";
            Document doc = Document.Companion.read(new ByteArrayInputStream(input), filename, "text/plain");
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            doc.writeVerified(() -> output, () -> new ByteArrayInputStream(output.toByteArray()));
            System.out.println(Base64.getEncoder().encodeToString(output.toByteArray()));
        }
    }
}
