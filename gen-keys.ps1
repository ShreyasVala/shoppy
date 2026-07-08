$ErrorActionPreference = "Stop"

$KeyDir = Join-Path $PSScriptRoot "infra\keys"
New-Item -ItemType Directory -Force -Path $KeyDir | Out-Null

$WorkDir = Join-Path $env:TEMP ("shoppy-keygen-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Force -Path $WorkDir | Out-Null

$JavaSource = @'
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Base64;

public class GenKeys {
  static String pem(String label, byte[] bytes) {
    String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(bytes);
    return "-----BEGIN " + label + "-----\n" + body + "\n-----END " + label + "-----\n";
  }

  public static void main(String[] args) throws Exception {
    Path dir = Paths.get(args[0]);
    Files.createDirectories(dir);
    KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
    gen.initialize(2048);
    KeyPair kp = gen.generateKeyPair();
    Files.writeString(dir.resolve("private.pem"), pem("PRIVATE KEY", kp.getPrivate().getEncoded()), StandardCharsets.US_ASCII);
    Files.writeString(dir.resolve("public.pem"), pem("PUBLIC KEY", kp.getPublic().getEncoded()), StandardCharsets.US_ASCII);
  }
}
'@

$JavaFile = Join-Path $WorkDir "GenKeys.java"
Set-Content -LiteralPath $JavaFile -Value $JavaSource -Encoding ASCII

javac $JavaFile
java -cp $WorkDir GenKeys $KeyDir

Remove-Item -LiteralPath $WorkDir -Recurse -Force
Write-Host "Keys written to infra\keys\ (private.pem is gitignored - never commit it)"
