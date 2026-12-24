package harness.ops;

import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import javax.lang.model.SourceVersion;
import static harness.ops.Workspace.*;

public final class Initialize {
    private static final String OWNERS = ".github/CODEOWNERS";
    private static final Pattern REMOTE = Pattern.compile("github\\.com[:/]([a-z0-9-]+)/([^/]+?)(?:\\.git)?$", Pattern.CASE_INSENSITIVE);
    private record Edit(Path source, Path destination, String text) {}

    private static String owner(Workspace w) throws Exception {
        if (w.exec("git","remote").lines().noneMatch("origin"::equals)) return null;
        var remote = REMOTE.matcher(w.exec("git","remote","get-url","origin").strip());
        if (!remote.find()) return null;
        require(!remote.group(1).equalsIgnoreCase("raw-anvil") || !remote.group(2).equalsIgnoreCase(PROJECT),
                "Use a new repository created from the template.");
        return remote.group(1);
    }

    static void validate(String name, String pkg) {
        require(name.matches("[a-z][a-z0-9]*(-[a-z0-9]+)*"), "Use -PprojectName=order-service");
        require(pkg.length()<=61 && pkg.matches("[a-z][a-z0-9]*(\\.[a-z][a-z0-9]*)*") &&
                SourceVersion.isName(pkg) && !pkg.split("\\.")[0].equals("java"),
                "Use -PbasePackage=com.example.orders with up to 61 characters");
        for (var part : pkg.split("\\."))
            require(!Set.of("common","util","core").contains(part), "Reserved package: " + part);
        require(!name.equals(PROJECT) || !pkg.equals(PACKAGE),"Change project or package");
    }

    public static void run(Workspace w, String name, String pkg) throws Exception {
        validate(name,pkg);
        require(w.exec("git","status","--porcelain","-uall").isEmpty(), "Commit or stash changes before initialization.");
        var account = owner(w);
        require(w.read("README.md").contains("<!-- template:start -->"), "Already initialized");
        var changes = new ArrayList<Edit>();
        for (var module : MODULES) {
            for (var prefix : List.of("", "example/")) {
                var target = w.path(prefix + name + module.substring(PROJECT.length()));
                require(Files.isDirectory(w.path(prefix + module)) &&
                        (name.equals(PROJECT) || Files.notExists(target,LinkOption.NOFOLLOW_LINKS)), "Check module " + target);
            }
        }
        for (var path : w.exec("git","ls-files","-z").split("\0")) {
            var src = w.path(path);
            require(Files.isRegularFile(src,LinkOption.NOFOLLOW_LINKS), "Expected regular file: " + path);
            if (path.equals(OWNERS) && account==null) {
                changes.add(new Edit(src,null,null));
                continue;
            }
            var dest = w.path(path.replace(PROJECT+"-",name+"-").replace("/java/"+BASE+"/","/java/"+pkg.replace('.','/')+"/"));
            require(src.equals(dest) || Files.notExists(dest,LinkOption.NOFOLLOW_LINKS), "Occupied target: " + dest);
            boolean text = path.matches(".*\\.(java|kts|sh|md|json|yml|txt)") || path.equals(OWNERS);
            if (!text && src.equals(dest)) continue;
            String body = null;
            if (text) {
                var original = w.read(path);
                body = path.equals("README.md") ? original.replaceAll("(?s)<!-- template:start -->.*?<!-- template:end -->\\s*", "") : original;
                body = body.replace(PROJECT,name).replace("harness.jar",name+".jar")
                        .replace(PACKAGE,pkg).replace(BASE,pkg.replace('.','/')).replace("# Spring Harness","# "+name);
                if (path.equals(OWNERS)) body = body.replace("@"+"raw-anvil","@"+account);
                if (src.equals(dest) && body.equals(original)) continue;
            }
            changes.add(new Edit(src,dest,body));
        }
        for (var edit : changes) {
            if (edit.destination==null) continue;
            if (!edit.source.equals(edit.destination)) {
                Files.createDirectories(edit.destination.getParent());
                Files.copy(edit.source,edit.destination);
            }
            if (edit.text!=null) Files.writeString(edit.destination,edit.text);
        }
        for (var edit : changes) if (!edit.source.equals(edit.destination)) {
            Files.delete(edit.source);
            for (var p=edit.source.getParent(); !p.equals(w.root()); p=p.getParent()) {
                try { Files.delete(p); }
                catch (DirectoryNotEmptyException e) { break; }
            }
        }
        System.out.println("Ready: "+name+" ("+pkg+"). Run ./gradlew check verifyApp");
    }
}
