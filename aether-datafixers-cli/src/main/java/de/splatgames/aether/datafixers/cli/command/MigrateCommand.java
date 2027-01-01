/*
 * Copyright (c) 2025 Splatgames.de Software and Contributors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package de.splatgames.aether.datafixers.cli.command;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticOptions;
import de.splatgames.aether.datafixers.cli.bootstrap.BootstrapLoader;
import de.splatgames.aether.datafixers.cli.format.FormatHandler;
import de.splatgames.aether.datafixers.cli.format.FormatRegistry;
import de.splatgames.aether.datafixers.cli.report.ReportFormatter;
import de.splatgames.aether.datafixers.cli.util.CliVersionProvider;
import de.splatgames.aether.datafixers.cli.util.TerminalText;
import de.splatgames.aether.datafixers.cli.util.VersionExtractor;
import de.splatgames.aether.datafixers.cli.util.VersionWriter;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;

/**
 * CLI command for migrating data files from one schema version to another.
 *
 * <p>The migrate command reads data files, applies the appropriate
 * {@link de.splatgames.aether.datafixers.api.fix.DataFix DataFix} instances
 * to transform the data, and writes the migrated output.</p>
 *
 * <h2>Usage Examples</h2>
 * <pre>{@code
 * # Migrate a single file to stdout
 * aether-cli migrate --from 100 --to 200 --type player --bootstrap com.example.MyBootstrap input.json
 *
 * # Migrate with auto-detected version from data field
 * aether-cli migrate --to 200 --type player --version-field dataVersion --bootstrap com.example.MyBootstrap input.json
 *
 * # Migrate multiple files in-place (keeps backups, unless --no-backup is given)
 * aether-cli migrate --to 200 --type player --bootstrap com.example.MyBootstrap *.json
 *
 * # Migrate to specific output directory
 * aether-cli migrate --to 200 --type player --output ./migrated/ --bootstrap com.example.MyBootstrap *.json
 *
 * # Generate migration report
 * aether-cli migrate --to 200 --type player --report --report-format json --bootstrap com.example.MyBootstrap input.json
 * }</pre>
 *
 * <h2>Version Field</h2>
 * <p>The migrated data carries the target version in the field named by {@code --version-field},
 * so a second run skips the file. With {@code --from} the field is only updated if the migrated
 * data has it; it is never created. The library itself does not touch any version field.</p>
 *
 * <h2>Exit Codes</h2>
 * <ul>
 *   <li>{@code 0} - All files were migrated or were up to date</li>
 *   <li>{@code 1} - One or more errors occurred, or the command line is wrong</li>
 * </ul>
 *
 * <h2>Output Modes</h2>
 * <ul>
 *   <li><b>Single file, no output:</b> Result is written to stdout</li>
 *   <li><b>Multiple files, no output:</b> Files are modified in-place (with backup unless
 *       {@code --no-backup} is set)</li>
 *   <li><b>Output file specified:</b> Result is written to the specified file or directory</li>
 * </ul>
 * <p>The output is UTF-8, whatever the encoding of the platform is. A file that already has the target
 * version is skipped: its content goes unchanged to stdout or to the output, and in-place it is
 * not touched. An existing file is replaced in one step, so a crash leaves either the old or the
 * new file.</p>
 *
 * <h2>Target Version</h2>
 * <p>The target version must not lie inside a fix. With a fix from version 100 to 200 and a file at
 * version 100, {@code --to 150} is an error for that file, and nothing is written: the fix would be left
 * out, but the file would get version 150, at which no fix starts any more.</p>
 *
 * @author Erik Pförtner
 * @see de.splatgames.aether.datafixers.cli.AetherCli
 * @see ValidateCommand
 * @since 0.3.0
 */
@Command(
        name = "migrate",
        description = "Migrate data files from one version to another.",
        mixinStandardHelpOptions = true,
        versionProvider = CliVersionProvider.class,
        exitCodeOnInvalidInput = 1,
        exitCodeListHeading = "%nExit codes:%n",
        exitCodeList = {
                "0:All files were migrated or were up to date",
                "1:At least one error, or a wrong command line"
        }
)
public class MigrateCommand implements Callable<Integer> {

    /**
     * List of input files to migrate.
     *
     * <p>Accepts one or more file paths. A directory is an error. Glob patterns
     * (e.g., {@code *.json}) are expanded by the shell before being passed to the CLI.</p>
     *
     * <p>CLI usage: positional arguments after all options</p>
     *
     * @see #output
     */
    @Parameters(
            index = "0..*",
            description = "Input file(s) to migrate.",
            arity = "1..*"
    )
    @Nullable
    private List<File> inputFiles;

    /**
     * Output file or directory for migrated data.
     *
     * <p>Behavior varies based on context:</p>
     * <ul>
     *   <li>If {@code null} and single input file: output goes to stdout</li>
     *   <li>If {@code null} and multiple input files: files are modified in-place</li>
     *   <li>If specified as file: only valid for single input file</li>
     *   <li>If specified as directory: migrated files are written there with original names</li>
     * </ul>
     *
     * <p>The directory must exist. An existing file is replaced without a backup.</p>
     *
     * <p>CLI usage: {@code -o <path>} or {@code --output <path>}</p>
     *
     * @see #backup
     * @see #writeOutput(File, String)
     */
    @Option(
            names = {"-o", "--output"},
            description = "Output file or directory (defaults to stdout for single file, or in-place with backup)."
    )
    @Nullable
    private File output;

    /**
     * Source data version for migration.
     *
     * <p>When specified, this version is used as the starting point for all files.
     * When {@code null}, the version is auto-detected from each file using the
     * field specified by {@link #versionField}.</p>
     *
     * <p>CLI usage: {@code --from <version>}</p>
     *
     * @see #toVersion
     * @see #versionField
     */
    @Option(
            names = {"--from"},
            description = "Source data version (default: read from the version field)."
    )
    @Nullable
    private Integer fromVersion;

    /**
     * Target data version for migration.
     *
     * <p>All input files will be migrated to this version. Files already at or
     * above this version are skipped (no migration needed). The value must not be above
     * the highest version that the bootstrap registers. A file is an error if a fix for its data starts
     * before this version and ends after it.</p>
     *
     * <p>This is a required option.</p>
     *
     * <p>CLI usage: {@code --to <version>}</p>
     *
     * @see #fromVersion
     */
    @Option(
            names = {"--to"},
            description = "Target data version.",
            required = true
    )
    private int toVersion;

    /**
     * Type reference identifier for the data being migrated.
     *
     * <p>This ID is used to look up the appropriate type definition and route
     * the data to the correct fixers. Common examples include "player", "world",
     * "entity", etc. The ID must be registered with a fix or a schema.</p>
     *
     * <p>This is a required option.</p>
     *
     * <p>CLI usage: {@code -t <type>} or {@code --type <type>}</p>
     *
     * @see TypeReference
     */
    @Option(
            names = {"-t", "--type"},
            description = "Type reference ID (e.g., 'player', 'world').",
            required = true
    )
    @Nullable
    private String typeId;

    /**
     * Path of the field that holds the data version.
     *
     * <p>Supports dot notation for nested fields (e.g., "meta.version" to access
     * {@code {"meta": {"version": 100}}}). The source version is read from this field
     * unless {@link #fromVersion} is specified.</p>
     *
     * <p>After the migration the field holds {@link #toVersion}. If the source version was
     * read from the field, it is always written, also when a fix removed it. With
     * {@link #fromVersion} it is updated if the migrated data has it, but not created.</p>
     *
     * <p>Default value: "dataVersion"</p>
     *
     * <p>CLI usage: {@code --version-field <path>}</p>
     *
     * @see VersionExtractor#extract(Object, de.splatgames.aether.datafixers.api.dynamic.DynamicOps, String)
     */
    @Option(
            names = {"--version-field"},
            description = "Path of the field that holds the data version, e.g. 'dataVersion' or 'meta.version' "
                    + "(default: dataVersion). "
                    + "The migrated data gets the version from --to there.",
            defaultValue = "dataVersion"
    )
    @Nullable
    private String versionField;

    /**
     * Serialization format identifier for input and output.
     *
     * <p>Determines which {@link FormatHandler} is used for parsing input files
     * and serializing output. Available formats can be listed with
     * {@code aether-cli info --formats}.</p>
     *
     * <p>Built-in formats:</p>
     * <ul>
     *   <li>{@code json-gson} - JSON using Google Gson (default)</li>
     *   <li>{@code json-jackson} - JSON using Jackson Databind</li>
     *   <li>{@code yaml-snakeyaml} - YAML using SnakeYAML</li>
     *   <li>{@code yaml-jackson} - YAML using Jackson</li>
     *   <li>{@code toml-jackson} - TOML using Jackson</li>
     *   <li>{@code xml-jackson} - XML using Jackson</li>
     * </ul>
     *
     * <p>CLI usage: {@code --format <format-id>}</p>
     *
     * @see FormatRegistry
     * @see FormatHandler
     */
    @Option(
            names = {"--format"},
            description = "Input/output format: json-gson, json-jackson, yaml-snakeyaml, yaml-jackson, "
                    + "toml-jackson, xml-jackson (default: json-gson).",
            defaultValue = "json-gson"
    )
    @Nullable
    private String format;

    /**
     * Whether to create backup files before in-place modification.
     *
     * <p>When {@code true} and files are modified in-place (no {@link #output}
     * specified with multiple files), the old file is kept next to the new one as
     * {@code NAME.bak.<UTC timestamp>}.</p>
     *
     * <p>Default value: {@code true}</p>
     *
     * <p>CLI usage: {@code --backup}, {@code --no-backup} or {@code --backup=false}</p>
     *
     * @see #writeOutput(File, String)
     */
    @Option(
            names = {"--backup"},
            description = "Keep the old file as NAME.bak.<UTC timestamp> when a file is replaced in place "
                    + "(on by default).",
            negatable = true,
            defaultValue = "true",
            fallbackValue = "true"
    )
    private boolean backup;

    /**
     * Fully qualified class name of the {@link DataFixerBootstrap} implementation.
     *
     * <p>The specified class must:</p>
     * <ul>
     *   <li>Implement {@link DataFixerBootstrap}</li>
     *   <li>Have a public no-argument constructor</li>
     *   <li>Be available on the classpath</li>
     * </ul>
     *
     * <p>This is a required option.</p>
     *
     * <p>CLI usage: {@code --bootstrap <fully.qualified.ClassName>}</p>
     *
     * @see BootstrapLoader#load(String)
     * @see DataFixerBootstrap
     */
    @Option(
            names = {"--bootstrap"},
            description = "Fully qualified class name of DataFixerBootstrap implementation.",
            required = true
    )
    @Nullable
    private String bootstrapClass;

    /**
     * Whether to generate a migration report.
     *
     * <p>When {@code true}, a report is generated for each migrated file containing
     * metadata such as source/target versions and migration duration. The report
     * format is controlled by {@link #reportFormat} and output destination by
     * {@link #reportFile}.</p>
     *
     * <p>Default value: {@code false}</p>
     *
     * <p>CLI usage: {@code --report}</p>
     *
     * @see #reportFormat
     * @see #reportFile
     * @see ReportFormatter
     */
    @Option(
            names = {"--report"},
            description = "Generate migration report."
    )
    private boolean generateReport;

    /**
     * Output format for the migration report.
     *
     * <p>Available formats:</p>
     * <ul>
     *   <li>{@code text} - Human-readable plain text (default)</li>
     *   <li>{@code json} - Machine-readable JSON format</li>
     * </ul>
     *
     * <p>Only used when {@link #generateReport} is {@code true}.</p>
     *
     * <p>CLI usage: {@code --report-format <format>}</p>
     *
     * @see #generateReport
     * @see ReportFormatter#forFormat(String)
     */
    @Option(
            names = {"--report-format"},
            description = "Report format: text, json (default: text).",
            defaultValue = "text"
    )
    @Nullable
    private String reportFormat;

    /**
     * Output file for the migration report.
     *
     * <p>When specified, the report is written to this file instead of stderr.
     * If {@code null}, the report is printed to stderr.</p>
     *
     * <p>Only used when {@link #generateReport} is {@code true}.</p>
     *
     * <p>CLI usage: {@code --report-file <path>}</p>
     *
     * @see #generateReport
     */
    @Option(
            names = {"--report-file"},
            description = "Write report to file instead of stderr."
    )
    @Nullable
    private File reportFile;

    /**
     * Whether to stop processing on the first error.
     *
     * <p>When {@code true}, no further file is processed after the first error. The
     * report, the diagnostics, and the summary for the files before it are still written,
     * and the exit code is 1. When {@code false}, processing continues with the
     * remaining files.</p>
     *
     * <p>Default value: {@code false}</p>
     *
     * <p>CLI usage: {@code --fail-fast}</p>
     */
    @Option(
            names = {"--fail-fast"},
            description = "Stop processing on first error (default: false).",
            defaultValue = "false"
    )
    private boolean failFast;

    /**
     * Whether to enable verbose output.
     *
     * <p>When {@code true}, additional information is printed to stderr including:</p>
     * <ul>
     *   <li>Progress messages for each file</li>
     *   <li>Skipped files (already at target version)</li>
     *   <li>Migration timing information</li>
     *   <li>Full stack traces for errors</li>
     * </ul>
     *
     * <p><b>Security note:</b> Full stack traces may expose internal implementation
     * details, file paths, and class names. Do not expose verbose output to untrusted
     * users if the CLI is wrapped in a service or web interface.</p>
     *
     * <p>Default value: {@code false}</p>
     *
     * <p>CLI usage: {@code -v} or {@code --verbose}</p>
     */
    @Option(
            names = {"-v", "--verbose"},
            description = "Print each file, a summary and stack traces."
    )
    private boolean verbose;

    /**
     * Whether to enable field-level diagnostics output.
     *
     * <p>When {@code true}, a detailed diagnostic report is generated for each
     * migrated file, including information about every fix execution, rule
     * application, and field-level operation (renames, removals, additions,
     * transforms, etc.).</p>
     *
     * <p>Diagnostics output is written alongside the migration report: to
     * {@link #reportFile} if specified, or to stderr otherwise. The output
     * format follows the selected {@link #reportFormat}.</p>
     *
     * <p>Default value: {@code false}</p>
     *
     * <p>CLI usage: {@code --diagnostics}</p>
     *
     * @see DiagnosticContext
     * @see de.splatgames.aether.datafixers.api.diagnostic.FieldOperation
     * @since 1.0.0
     */
    @Option(
            names = {"--diagnostics"},
            description = "Enable field-level diagnostics output showing detailed fix and field operation information."
    )
    private boolean diagnostics;

    /**
     * Whether to pretty-print the output.
     *
     * <p>When {@code true}, output is formatted with indentation and line breaks
     * for human readability. When {@code false}, output is compact (single line).</p>
     *
     * <p>Default value: {@code true}</p>
     *
     * <p>CLI usage: {@code --pretty}, {@code --no-pretty} or {@code --pretty=false}</p>
     *
     * @see FormatHandler#serialize(Object, String, boolean)
     */
    @Option(
            names = {"--pretty"},
            description = "Indent the output (on by default).",
            negatable = true,
            defaultValue = "true",
            fallbackValue = "true"
    )
    private boolean prettyPrint;

    /**
     * Files that this run has written into the output directory.
     */
    private final Set<Path> writtenFiles = new HashSet<>();

    /**
     * Executes the migrate command.
     *
     * <p>This method performs the following steps:</p>
     * <ol>
     *   <li>Checks the options and loads the {@link DataFixerBootstrap} from {@link #bootstrapClass}.
     *       A wrong option or an unknown format, type, or target version ends the command before
     *       the first file is read</li>
     *   <li>Checks the destinations of all files, see {@link #findOutputProblem(List)}</li>
     *   <li>Iterates through all {@link #inputFiles} and migrates each one</li>
     *   <li>Writes the migration report if {@link #generateReport} is enabled, and the
     *       diagnostics if {@link #diagnostics} is enabled</li>
     *   <li>Prints a summary of migrated, skipped, and failed files</li>
     * </ol>
     *
     * <p>After an error in a file, the remaining files are still processed, unless
     * {@link #failFast} is set. The report and the summary are written in both cases.</p>
     *
     * @return {@code 0} if all files were migrated or were up to date,
     *         {@code 1} if any errors occurred
     * @see #processFile(File, AetherDataFixer, RecordingBootstrap, FormatHandler, TypeReference, DataVersion, ReportFormatter)
     */
    @Override
    @NotNull
    public Integer call() {
        try {
            // 0. Check the options that need no bootstrap
            if (this.toVersion < 0) {
                System.err.println("Error: --to version must be non-negative, got: " + this.toVersion);
                return 1;
            }
            if (this.fromVersion != null && this.fromVersion < 0) {
                System.err.println("Error: --from version must be non-negative, got: " + this.fromVersion);
                return 1;
            }
            final ReportFormatter formatter;
            try {
                formatter = ReportFormatter.forFormat(
                        Objects.requireNonNull(this.reportFormat, "--report-format has a default"));
            } catch (final IllegalArgumentException e) {
                System.err.println(TerminalText.neutralize(e.getMessage()));
                System.err.println("Available report formats: "
                        + String.join(", ", ReportFormatter.availableFormats()));
                return 1;
            }
            final FormatHandler<?> handler = FormatRegistry.get(
                    Objects.requireNonNull(this.format, "--format has a default"));
            if (handler == null) {
                System.err.println("Unknown format: " + TerminalText.neutralize(this.format));
                System.err.println("Available formats: " + FormatRegistry.availableFormats());
                return 1;
            }

            // 1. Load bootstrap and create fixer
            final RecordingBootstrap bootstrap = new RecordingBootstrap(BootstrapLoader.load(
                    Objects.requireNonNull(this.bootstrapClass, "--bootstrap is required")));
            final DataVersion targetVersion = new DataVersion(this.toVersion);
            final AetherDataFixer fixer = new DataFixerRuntimeFactory()
                    .create(targetVersion, bootstrap);

            // 2. Check type, target version, and destinations
            final TypeReference typeRef = new TypeReference(
                    Objects.requireNonNull(this.typeId, "--type is required"));
            final List<File> files = Objects.requireNonNull(this.inputFiles, "inputFiles positional arg required");
            String problem = bootstrap.findProblem(typeRef.getId(), this.toVersion);
            if (problem == null) {
                problem = findOutputProblem(files);
            }
            if (problem != null) {
                System.err.println(problem);
                return 1;
            }

            // 3. Process files
            int migratedCount = 0;
            int skippedCount = 0;
            int errorCount = 0;
            final StringBuilder reportBuilder = new StringBuilder();
            final StringBuilder diagnosticBuilder = new StringBuilder();

            for (final File inputFile : files) {
                try {
                    final MigrationResult result = processFile(
                            inputFile, fixer, bootstrap, handler, typeRef, targetVersion, formatter);
                    if (result.skipped) {
                        skippedCount++;
                    } else {
                        migratedCount++;
                    }
                    if (!result.report.isEmpty()) {
                        reportBuilder.append(result.report).append("\n");
                    }
                    if (!result.diagnosticOutput.isEmpty()) {
                        diagnosticBuilder.append(result.diagnosticOutput).append("\n");
                    }
                } catch (final Exception | OutOfMemoryError | StackOverflowError e) {
                    // A file that is too large or nested too deeply for this JVM is the error of this file. What
                    // it needed is free again here, so the files after it are still migrated
                    errorCount++;
                    System.err.println("Error processing " + TerminalText.neutralize(inputFile) + ": " + ErrorMessages.of(e));
                    if (this.verbose) {
                        TerminalText.printStackTrace(e, System.err);
                    }
                    if (this.failFast) {
                        break;
                    }
                }
            }

            // 4. Write report, diagnostics, and summary, also after an error
            boolean reportsWritten = true;
            try {
                writeReports(reportBuilder.toString(), diagnosticBuilder.toString());
            } catch (final IOException e) {
                reportsWritten = false;
                System.err.println("Error writing report " + TerminalText.neutralize(this.reportFile) + ": " + ErrorMessages.of(e));
                if (this.verbose) {
                    TerminalText.printStackTrace(e, System.err);
                }
            }
            if (files.size() > 1 || this.verbose) {
                System.err.println("Completed: " + migratedCount + " migrated, "
                        + skippedCount + " skipped, " + errorCount + " errors");
            }

            return errorCount > 0 || !reportsWritten ? 1 : 0;

        } catch (final Exception e) {
            System.err.println("Fatal error: " + ErrorMessages.of(e));
            if (this.verbose) {
                TerminalText.printStackTrace(e, System.err);
            }
            return 1;
        }
    }

    /**
     * Writes the report and the diagnostics to {@link #reportFile} or to stderr.
     *
     * <p>A report replaces the file, diagnostics are appended to it. Empty texts write nothing.</p>
     *
     * @param report           the entries of all migrated files, must not be {@code null}
     * @param diagnosticOutput the diagnostics of all migrated files, must not be {@code null}
     * @throws IOException if the file cannot be written
     */
    private void writeReports(@NotNull final String report, @NotNull final String diagnosticOutput)
            throws IOException {
        if (!report.isEmpty()) {
            if (this.reportFile != null) {
                Files.writeString(this.reportFile.toPath(), report, StandardCharsets.UTF_8);
            } else {
                System.err.println(report);
            }
        }
        if (!diagnosticOutput.isEmpty()) {
            if (this.reportFile != null) {
                Files.writeString(this.reportFile.toPath(), diagnosticOutput,
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND);
            } else {
                System.err.println(diagnosticOutput);
            }
        }
    }

    /**
     * Checks where the results go, before anything is written.
     *
     * <p>Finds a missing directory, a file as the output of several inputs, and two inputs
     * whose results would go to the same file, so that only the last one would be kept. The
     * same input named twice counts as well: in-place it would be migrated twice.</p>
     *
     * @param files the input files, must not be {@code null}
     * @return the message for the user, or {@code null} if there is no problem
     * @throws IOException if a path cannot be resolved
     */
    @Nullable
    private String findOutputProblem(@NotNull final List<File> files) throws IOException {
        final boolean toDirectory = this.output != null && this.output.isDirectory();
        if (this.output != null && !toDirectory) {
            if (files.size() > 1) {
                return "Output must be a directory when multiple input files are specified";
            }
            final Path parent = this.output.toPath().getParent();
            return parent != null && !Files.isDirectory(parent)
                    ? "Output directory does not exist: " + TerminalText.neutralize(parent)
                    : null;
        }

        if (files.size() == 1) {
            return null;
        }
        final Set<Path> targets = new HashSet<>();
        for (final File inputFile : files) {
            final Path target = this.output != null
                    ? this.output.toPath().resolve(inputFile.getName())
                    : inputFile.toPath();
            // The real path also finds two spellings or links of one file
            final Path key = Files.exists(target) ? target.toRealPath() : target.toAbsolutePath().normalize();
            if (!targets.add(key)) {
                return "Several input files would be written to " + TerminalText.neutralize(target);
            }
        }
        return null;
    }

    /**
     * Processes a single file for migration.
     *
     * <p>This method performs the complete migration workflow for one file:</p>
     * <ol>
     *   <li>Reads the file and parses it with the format handler</li>
     *   <li>Determines the source version (from {@link #fromVersion} or extracted from data)</li>
     *   <li>Passes the content on unchanged if the file is already at or above the target version</li>
     *   <li>Checks that the target version does not lie inside a fix that starts at or after the
     *       source version</li>
     *   <li>Applies the data fixer to migrate the data</li>
     *   <li>Checks that the result still has the format of the handler</li>
     *   <li>Writes the target version into the {@link #versionField}</li>
     *   <li>Serializes the result (pretty or compact based on {@link #prettyPrint})</li>
     *   <li>Writes the output using {@link #writeOutput(File, String)}</li>
     *   <li>Optionally generates a migration report and the diagnostics</li>
     * </ol>
     *
     * @param <T>           the underlying data representation type (e.g., JsonElement, JsonNode)
     * @param inputFile     the file to migrate, must not be {@code null}
     * @param fixer         the data fixer instance to use for migration, must not be {@code null}
     * @param bootstrap     the bootstrap that knows the registered fixes, must not be {@code null}
     * @param handler       the format handler for parsing and serialization, must not be {@code null}
     * @param typeRef       the type reference for routing the data, must not be {@code null}
     * @param targetVersion the target version to migrate to, must not be {@code null}
     * @param formatter     the formatter for the report and the diagnostics, must not be {@code null}
     * @return a {@link MigrationResult} with the report and the diagnostics of the file
     * @throws IOException              if reading or writing the file fails
     * @throws IllegalArgumentException if the version is missing or invalid, if the target version
     *                                  lies inside a fix, or if the result cannot be written in the
     *                                  format of the handler
     * @see #call()
     * @see #writeOutput(File, String)
     */
    @NotNull
    private <T> MigrationResult processFile(@NotNull final File inputFile,
                                            @NotNull final AetherDataFixer fixer,
                                            @NotNull final RecordingBootstrap bootstrap,
                                            @NotNull final FormatHandler<T> handler,
                                            @NotNull final TypeReference typeRef,
                                            @NotNull final DataVersion targetVersion,
                                            @NotNull final ReportFormatter formatter) throws IOException {
        Preconditions.checkNotNull(inputFile, "inputFile must not be null");
        Preconditions.checkNotNull(fixer, "fixer must not be null");
        Preconditions.checkNotNull(bootstrap, "bootstrap must not be null");
        Preconditions.checkNotNull(handler, "handler must not be null");
        Preconditions.checkNotNull(typeRef, "typeRef must not be null");
        Preconditions.checkNotNull(targetVersion, "targetVersion must not be null");
        Preconditions.checkNotNull(formatter, "formatter must not be null");

        final Instant startTime = Instant.now();

        final String original = InputFiles.readUnchanged(inputFile);
        final String content = InputFiles.withoutByteOrderMark(original);
        final T data = handler.parse(content);

        // Determine source version
        final String field = Objects.requireNonNull(this.versionField, "--version-field has a default");
        final DataVersion sourceVersion = this.fromVersion != null
                ? new DataVersion(this.fromVersion)
                : VersionExtractor.extract(data, handler.ops(), field);

        // Check if migration is needed
        if (sourceVersion.getVersion() >= targetVersion.getVersion()) {
            writeUnchanged(inputFile, original);
            if (this.verbose) {
                System.err.println("Skipping " + TerminalText.neutralize(inputFile) + " (already at v"
                        + sourceVersion.getVersion() + ")");
            }
            return new MigrationResult(true, "", "");
        }

        final String cutFix = bootstrap.findCutFix(
                typeRef.getId(), sourceVersion.getVersion(), targetVersion.getVersion());
        if (cutFix != null) {
            throw new IllegalArgumentException(cutFix);
        }

        // A fix may change the data that it gets, so look at the form of the version now
        final boolean versionIsString = this.fromVersion == null
                && VersionExtractor.isString(data, handler.ops(), field);

        // Perform migration (with diagnostics if enabled)
        final TaggedDynamic tagged = new TaggedDynamic(typeRef, new Dynamic<>(handler.ops(), data));
        final DiagnosticContext diagCtx = this.diagnostics
                ? DiagnosticContext.create(DiagnosticOptions.builder()
                        .captureSnapshots(false)
                        .captureRuleDetails(true)
                        .captureFieldDetails(true)
                        .build())
                : null;
        final TaggedDynamic migrated = diagCtx != null
                ? fixer.update(tagged, sourceVersion, targetVersion, diagCtx)
                : fixer.update(tagged, sourceVersion, targetVersion);

        // Store the new version and write the output
        final Dynamic<T> result = requireFormat(migrated.value(), handler);
        final Dynamic<T> versioned = this.fromVersion == null
                ? VersionWriter.write(result, field, targetVersion, versionIsString)
                : VersionWriter.writeIfPresent(result, field, targetVersion);
        writeOutput(inputFile, handler.serialize(versioned.value(), content, this.prettyPrint));

        final Duration duration = Duration.between(startTime, Instant.now());

        if (this.verbose) {
            System.err.println("Migrated: " + TerminalText.neutralize(inputFile)
                    + " (v" + sourceVersion.getVersion() + " -> v" + targetVersion.getVersion()
                    + " in " + duration.toMillis() + "ms)");
        }

        final String report = this.generateReport
                ? formatter.formatSimple(
                        TerminalText.neutralize(inputFile.getName()),
                        typeRef.getId(),
                        sourceVersion.getVersion(),
                        targetVersion.getVersion(),
                        duration)
                : "";
        final String diagnosticOutput = diagCtx != null
                ? formatter.formatDiagnostic(TerminalText.neutralize(inputFile.getName()), typeRef.getId(), diagCtx.getReport())
                : "";
        return new MigrationResult(false, report, diagnosticOutput);
    }

    /**
     * Checks that the fixes returned data of the format in which the file is written.
     *
     * <p>A fix returns data of the ops it was written with, whatever it was given. The
     * serializer of another format fails on such data or writes something meaningless.</p>
     *
     * @param <T>     the underlying data representation type of the handler
     * @param result  the migrated data, must not be {@code null}
     * @param handler the handler that will serialize the data, must not be {@code null}
     * @return the same data with the type of the handler
     * @throws IllegalArgumentException if the ops of the data and of the handler differ
     */
    @NotNull
    @SuppressWarnings("unchecked")
    private <T> Dynamic<T> requireFormat(@NotNull final Dynamic<?> result, @NotNull final FormatHandler<T> handler) {
        final DynamicOps<?> actual = result.ops();
        final DynamicOps<T> expected = handler.ops();
        if (actual.getClass() != expected.getClass()) {
            throw new IllegalArgumentException("The fixes returned " + actual.getClass().getSimpleName()
                    + " data, but --format " + handler.formatId() + " needs " + expected.getClass().getSimpleName()
                    + ". Use the format the fixes are written for.");
        }
        return (Dynamic<T>) result;
    }

    /**
     * Passes on the content of a file that needs no migration.
     *
     * <p>In-place the file is not touched, and neither is an output that is the input itself.</p>
     *
     * @param inputFile the original input file, must not be {@code null}
     * @param content   its content, must not be {@code null}
     * @throws IOException if writing fails
     */
    private void writeUnchanged(@NotNull final File inputFile, @NotNull final String content) throws IOException {
        if (this.output != null) {
            final Path target = resolveOutput(inputFile);
            if (!Files.exists(target) || !Files.isSameFile(target, inputFile.toPath())) {
                writeFile(target, content);
            }
        } else if (Objects.requireNonNull(this.inputFiles, "inputFiles set by picocli").size() == 1) {
            printData(content);
        }
    }

    /**
     * Writes the migrated content to the appropriate destination.
     *
     * <p>The output destination is determined by the following rules:</p>
     * <ol>
     *   <li>If {@link #output} is specified and is a directory: write to
     *       {@code output/inputFile.getName()}</li>
     *   <li>If {@link #output} is specified and is a file (single input only):
     *       write directly to that file</li>
     *   <li>If {@link #output} is {@code null} and single input file:
     *       write to stdout</li>
     *   <li>If {@link #output} is {@code null} and multiple input files:
     *       write in-place, keeping a backup if {@link #backup} is enabled</li>
     * </ol>
     *
     * @param inputFile the original input file (used for naming and backup), must not be {@code null}
     * @param content   the migrated content to write, must not be {@code null}
     * @throws IOException if writing the file fails; an existing file is unchanged then
     * @see #output
     * @see #backup
     * @see FileReplacer
     */
    private void writeOutput(@NotNull final File inputFile, @NotNull final String content) throws IOException {
        Preconditions.checkNotNull(inputFile, "inputFile must not be null");
        Preconditions.checkNotNull(content, "content must not be null");

        if (this.output != null) {
            writeFile(resolveOutput(inputFile), content);
        } else if (Objects.requireNonNull(this.inputFiles, "inputFiles set by picocli").size() == 1) {
            printData(content + System.lineSeparator());
        } else {
            FileReplacer.replace(inputFile.toPath(), content, this.backup);
        }
    }

    /**
     * Returns the file to which {@link #output} sends the result of an input file.
     *
     * @param inputFile the input file, must not be {@code null}
     * @return the file below the output directory, or the output file itself
     */
    @NotNull
    private Path resolveOutput(@NotNull final File inputFile) {
        final File target = Objects.requireNonNull(this.output, "output must be set");
        return target.isDirectory() ? target.toPath().resolve(inputFile.getName()) : target.toPath();
    }

    /**
     * Writes a file that was named with {@link #output}.
     *
     * <p>An existing regular file is replaced in one step, and a new file gets its name when it is
     * complete. Something else, such as {@code /dev/null}, is written to directly.</p>
     *
     * @param target  the file to write, must not be {@code null}
     * @param content the content, must not be {@code null}
     * @throws IOException if writing fails, or if this run has already written the file for
     *                     another input, for example because the file system does not
     *                     distinguish upper and lower case
     */
    private void writeFile(@NotNull final Path target, @NotNull final String content) throws IOException {
        if (Files.isRegularFile(target)) {
            if (this.writtenFiles.contains(target.toRealPath())) {
                throw new IOException("Several input files would be written to " + TerminalText.neutralize(target));
            }
            if (!Files.isWritable(target)) {
                throw new AccessDeniedException(target.toString(), null, "The file is not writable");
            }
            FileReplacer.replace(target, content, false);
        } else if (Files.notExists(target, LinkOption.NOFOLLOW_LINKS)) {
            FileReplacer.create(target, content);
        } else {
            Files.writeString(target, content, StandardCharsets.UTF_8);
        }
        if (Files.isRegularFile(target)) {
            this.writtenFiles.add(target.toRealPath());
        }
    }

    /**
     * Prints data to stdout as UTF-8.
     *
     * <p>The bytes bypass the encoding of {@link System#out}, which replaces characters that
     * the platform encoding does not have.</p>
     *
     * @param content the text to print, must not be {@code null}
     * @throws IOException if stdout does not accept the data, for example because the disk
     *                     behind a redirection is full
     */
    private static void printData(@NotNull final String content) throws IOException {
        final byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        System.out.write(bytes, 0, bytes.length);
        if (System.out.checkError()) {
            throw new IOException("Cannot write to the standard output");
        }
    }

    /**
     * Holds the result of a single file migration operation.
     *
     * @param skipped          whether the file already had the target version
     * @param report           the formatted migration report string, empty if reporting is disabled
     *                         or if the file was skipped
     * @param diagnosticOutput the formatted diagnostic report string, empty if diagnostics are disabled
     *                         or if the file was skipped
     * @see #processFile(File, AetherDataFixer, RecordingBootstrap, FormatHandler, TypeReference, DataVersion, ReportFormatter)
     * @see ReportFormatter
     */
    private record MigrationResult(boolean skipped, @NotNull String report, @NotNull String diagnosticOutput) {
    }
}
