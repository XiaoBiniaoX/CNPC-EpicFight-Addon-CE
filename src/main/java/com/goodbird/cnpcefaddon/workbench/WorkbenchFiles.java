package com.goodbird.cnpcefaddon.workbench;

import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public final class WorkbenchFiles {
    public static final int MAX_JSON_BYTES = 16 * 1024 * 1024;
    public record Entry(String id, String directory, String source, CombatFormat format, JsonObject data, String error, int actions) {
        public WorkbenchProject open() {
            if (!error.isEmpty()) throw new IllegalArgumentException(error);
            return data.has("efblueprint") ? WorkbenchProject.fromJson(data) : new WorkbenchProject(format, id, directory, source, data);
        }
    }
    private WorkbenchFiles() {}

    public static Entry parse(String name, String source, String text, CombatFormat fallback) {
        String[] parts = name.replace('\\', '/').split("/");
        CombatFormat format = fallback; String directory = fallback.npcDirectory, id = "customnpcs:" + parts[parts.length - 1].replaceFirst("\\.json$", "");
        for (int i = 0; i + 3 < parts.length; i++) if (parts[i].equals("data")) {
            Optional<CombatFormat> found = CombatFormat.forDirectory(parts[i + 2]);
            if (found.isPresent()) {
                format = found.get(); directory = parts[i + 2];
                id = parts[i + 1] + ":" + String.join("/", Arrays.copyOfRange(parts, i + 3, parts.length)).replaceFirst("\\.json$", ""); break;
            }
        }
        try {
            JsonElement data = JsonParser.parseString(text);
            if (!data.isJsonObject()) throw new IllegalArgumentException(tr("file.root_object"));
            WorkbenchProject project = data.getAsJsonObject().has("efblueprint") ? WorkbenchProject.fromJson(data.getAsJsonObject())
                    : new WorkbenchProject(format, id, directory, source, data.getAsJsonObject());
            int actions = (int)project.graph.nodes.values().stream().filter(n -> n.kind == CombatGraph.Kind.ACTION).count();
            return new Entry(project.id, project.directory, source, project.format, data.getAsJsonObject(), "", actions);
        } catch (RuntimeException e) {
            return new Entry(id, directory, source, format, new JsonObject(), tr("file.parse_error", e.getMessage()), 0);
        }
    }

    public static List<Entry> read(Path path, CombatFormat fallback) throws IOException {
        List<Entry> result = new ArrayList<>();
        if (Files.isDirectory(path)) {
            try (var files = Files.walk(path)) {
                long total = 0;
                for (Path file : files.filter(Files::isRegularFile).filter(p -> supported(p.toString())).toList()) {
                    long size = Files.size(file); total += size;
                    if (size > MAX_JSON_BYTES || total > 64L * 1024 * 1024) throw new IOException(tr("file.import_size"));
                    result.add(parse(file.toString(), file.toString(), Files.readString(file, StandardCharsets.UTF_8), fallback));
                }
            }
        } else if (path.toString().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            try (ZipFile zip = new ZipFile(path.toFile(), StandardCharsets.UTF_8)) {
                long total = 0;
                for (ZipEntry entry : Collections.list(zip.entries())) if (!entry.isDirectory() && supported(entry.getName())) {
                    byte[] bytes;
                    try (InputStream input = zip.getInputStream(entry)) { bytes = input.readNBytes(MAX_JSON_BYTES + 1); }
                    total += bytes.length;
                    if (bytes.length > MAX_JSON_BYTES || total > 64L * 1024 * 1024) throw new IOException(tr("file.import_size"));
                    result.add(parse(entry.getName(), path + "!/" + entry.getName(), new String(bytes, StandardCharsets.UTF_8), fallback));
                }
            }
        } else {
            if (Files.size(path) > MAX_JSON_BYTES) throw new IOException(tr("file.json_size"));
            result.add(parse(path.toString(), path.toString(), Files.readString(path, StandardCharsets.UTF_8), fallback));
        }
        if (result.isEmpty()) throw new IOException(tr("file.no_configs"));
        return result;
    }

    public static boolean supported(String name) {
        if (!name.endsWith(".json")) return false;
        for (String part : name.replace('\\', '/').split("/")) if (CombatFormat.forDirectory(part).isPresent()) return true;
        return name.endsWith(".efblueprint.json");
    }

    public static String nativePath(WorkbenchProject project) {
        if (!project.id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || project.id.contains("..")) throw new IllegalArgumentException(tr("file.resource_id", project.id));
        if (CombatFormat.forDirectory(project.directory).orElse(null) != project.format) throw new IllegalArgumentException(tr("file.directory"));
        String[] id = project.id.split(":", 2);
        return "data/" + id[0] + "/" + project.directory + "/" + id[1] + ".json";
    }

    public static void save(Path target, JsonObject json, boolean overwrite) throws IOException {
        write(target, WorkbenchProject.GSON.toJson(json).getBytes(StandardCharsets.UTF_8), overwrite);
    }

    public static void exportPack(Path target, List<WorkbenchProject> projects, boolean overwrite) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Set<String> paths = new HashSet<>();
        try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("pack.mcmeta"));
            zip.write("{\"pack\":{\"pack_format\":15,\"description\":\"NPC Combat Workbench export\"}}".getBytes(StandardCharsets.UTF_8)); zip.closeEntry();
            for (WorkbenchProject project : projects) {
                String path = nativePath(project);
                if (!paths.add(path)) throw new IllegalArgumentException(tr("file.duplicate", path));
                zip.putNextEntry(new ZipEntry(path));
                zip.write(WorkbenchProject.GSON.toJson(project.nativeJson()).getBytes(StandardCharsets.UTF_8)); zip.closeEntry();
            }
        }
        write(target, bytes.toByteArray(), overwrite);
    }

    private static void write(Path target, byte[] bytes, boolean overwrite) throws IOException {
        target = target.toAbsolutePath().normalize();
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), "efblueprint-", ".tmp");
        try {
            Files.write(temp, bytes);
            if (overwrite) {
                try { Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
                catch (AtomicMoveNotSupportedException e) { Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING); }
            } else Files.move(temp, target);
        } finally { Files.deleteIfExists(temp); }
    }
}
