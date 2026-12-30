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

import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.cli.bootstrap.BootstrapLoader;
import de.splatgames.aether.datafixers.cli.format.FormatHandler;
import de.splatgames.aether.datafixers.cli.format.FormatRegistry;
import de.splatgames.aether.datafixers.cli.util.CliVersionProvider;
import de.splatgames.aether.datafixers.cli.util.TerminalText;
import de.splatgames.aether.datafixers.cli.util.VersionExtractor;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.io.File;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;

/**
 * CLI command to check data file versions and determine if migration is needed.
 *
 * <p>This command validates that data files contain version information and checks
 * whether the version is at or above the target version. It does <b>not</b> validate
 * schema compliance — only version numbers are checked. For full schema validation,
 * use the programmatic {@code SchemaValidator} API from the schema-tools module.</p>
 *
 * <p>The command is useful for batch pre-migration checks in CI/CD pipelines
 * to identify files that need migration without modifying them.</p>
 *
 * <h2>Usage Examples</h2>
 * <pre>{@code
 * # Validate a single file
 * aether-cli validate --to 200 --type player --bootstrap com.example.MyBootstrap input.json
 *
 * # Validate multiple files
 * aether-cli validate --to 200 --type player --bootstrap com.example.MyBootstrap *.json
 *
 * # Validate with custom version field
 * aether-cli validate --to 200 --type player --version-field meta.version --bootstrap com.example.MyBootstrap input.json
 * }</pre>
 *
 * <h2>Exit Codes</h2>
 * <ul>
 *   <li>{@code 0} - All files are up-to-date (no migration needed)</li>
 *   <li>{@code 1} - An error occurred (e.g., file not found, parse error, unknown type or target
 *       version, target version in the middle of a fix, wrong command line)</li>
 *   <li>{@code 2} - One or more files need migration</li>
 * </ul>
 *
 * <h2>Output Format</h2>
 * <p>For each file, the command outputs one of:</p>
 * <ul>
 *   <li>{@code OK: filename (vN)} - File is at or above target version</li>
 *   <li>{@code MIGRATE: filename (vN -> vM)} - File needs migration</li>
 *   <li>{@code ERROR: filename - message} - File could not be validated</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see de.splatgames.aether.datafixers.cli.AetherCli
 * @see MigrateCommand
 * @since 0.3.0
 */
@Command(
        name = "validate",
        description = "Check data file versions and report which files need migration (does not validate schema compliance).",
        mixinStandardHelpOptions = true,
        versionProvider = CliVersionProvider.class,
        exitCodeOnInvalidInput = 1,
        exitCodeListHeading = "%nExit codes:%n",
        exitCodeList = {
                "0:No file needs a migration",
                "1:At least one error, or a wrong command line",
                "2:No errors, but at least one file needs a migration"
        }
)
public class ValidateCommand implements Callable<Integer> {

    /**
     * List of input files to validate.
     *
     * <p>Accepts one or more file paths. Glob patterns (e.g., {@code *.json})
     * are expanded by the shell before being passed to the CLI. Each file is
     * checked independently and results are reported individually.</p>
     *
     * <p>CLI usage: positional arguments after all options</p>
     */
    @Parameters(
            index = "0..*",
            description = "Input file(s) to validate.",
            arity = "1..*"
    )
    @Nullable
    private List<File> inputFiles;

    /**
     * Type reference identifier for the data being validated.
     *
     * <p>This ID identifies the type of data in the files. It must be registered with a
     * fix or a schema of the bootstrap.</p>
     *
     * <p>This is a required option.</p>
     *
     * <p>CLI usage: {@code -t <type>} or {@code --type <type>}</p>
     *
     * @see de.splatgames.aether.datafixers.api.TypeReference
     */
    @Option(
            names = {"-t", "--type"},
            description = "Type reference ID (e.g., 'player', 'world').",
            required = true
    )
    @Nullable
    private String typeId;

    /**
     * Field path for extracting the data version from input files.
     *
     * <p>Supports dot notation for nested fields (e.g., "meta.version" to access
     * {@code {"meta": {"version": 100}}}). The extracted version is compared
     * against {@link #toVersion} to determine if migration is needed.</p>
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
                    + "(default: dataVersion).",
            defaultValue = "dataVersion"
    )
    @Nullable
    private String versionField;

    /**
     * Serialization format identifier for parsing input files.
     *
     * <p>Determines which {@link FormatHandler} is used for parsing the input.
     * Available formats can be listed with {@code aether-cli info --formats}.</p>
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
            description = "Input format: json-gson, json-jackson, yaml-snakeyaml, yaml-jackson, "
                    + "toml-jackson, xml-jackson (default: json-gson).",
            defaultValue = "json-gson"
    )
    @Nullable
    private String format;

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
     * Target data version to validate against.
     *
     * <p>Files with a version number less than this value are reported as
     * needing migration. Files at or above this version are reported as
     * up-to-date. The value must not be above the highest version that the bootstrap
     * registers.</p>
     *
     * <p>This is a required option.</p>
     *
     * <p>CLI usage: {@code --to <version>}</p>
     */
    @Option(
            names = {"--to"},
            description = "Target version to check against.",
            required = true
    )
    private int toVersion;

    /**
     * Executes the validate command.
     *
     * <p>This method performs the following steps:</p>
     * <ol>
     *   <li>Loads the {@link DataFixerBootstrap} from {@link #bootstrapClass}</li>
     *   <li>Creates an {@link AetherDataFixer} instance for the target version</li>
     *   <li>Checks that the type and the target version are registered</li>
     *   <li>Resolves the {@link FormatHandler} for the specified {@link #format}</li>
     *   <li>Iterates through all {@link #inputFiles} and validates each one</li>
     *   <li>Prints the validation status for each file</li>
     *   <li>Prints a summary with counts of up-to-date, needs-migration, and error files</li>
     * </ol>
     *
     * <p>Exit codes:</p>
     * <ul>
     *   <li>{@code 0} - All files are up-to-date</li>
     *   <li>{@code 1} - One or more errors occurred</li>
     *   <li>{@code 2} - No errors, but one or more files need migration</li>
     * </ul>
     *
     * @return exit code indicating validation result
     * @see #validateFile(File, FormatHandler, RecordingBootstrap, DataVersion)
     */
    @Override
    @NotNull
    public Integer call() {
        if (this.toVersion < 0) {
            System.err.println("Error: --to version must be non-negative, got: " + this.toVersion);
            return 1;
        }

        try {
            final DataFixerBootstrap bootstrap = BootstrapLoader.load(
                    Objects.requireNonNull(this.bootstrapClass, "--bootstrap is required"));
            final DataVersion targetVersion = new DataVersion(this.toVersion);
            // Validate that the bootstrap configuration is correct by creating a DataFixer.
            // The instance itself is not needed for version checking, but creation verifies
            // that schemas and fixes register without errors.
            final RecordingBootstrap recording = new RecordingBootstrap(bootstrap);
            new DataFixerRuntimeFactory().create(targetVersion, recording);
            final String problem = recording.findProblem(
                    Objects.requireNonNull(this.typeId, "--type is required"), this.toVersion);
            if (problem != null) {
                System.err.println(problem);
                return 1;
            }

            final FormatHandler<?> handler = FormatRegistry.get(
                    Objects.requireNonNull(this.format, "--format has a default"));
            if (handler == null) {
                System.err.println("Unknown format: " + TerminalText.neutralize(this.format));
                System.err.println("Available formats: " + FormatRegistry.availableFormats());
                return 1;
            }

            int needsMigration = 0;
            int upToDate = 0;
            int errors = 0;

            final List<File> files = Objects.requireNonNull(this.inputFiles, "inputFiles positional arg required");
            for (final File file : files) {
                final ValidationResult result = validateFile(file, handler, recording, targetVersion);
                switch (result.status) {
                    case UP_TO_DATE -> {
                        upToDate++;
                        System.out.println("OK: " + TerminalText.neutralize(file) + " (v" + result.version + ")");
                    }
                    case NEEDS_MIGRATION -> {
                        needsMigration++;
                        System.out.println("MIGRATE: " + TerminalText.neutralize(file)
                                + " (v" + result.version + " -> v" + targetVersion.getVersion() + ")");
                    }
                    case ERROR -> {
                        errors++;
                        System.out.println("ERROR: " + TerminalText.neutralize(file) + " - " + result.message);
                    }
                }
            }

            System.out.println();
            System.out.println("Summary: " + upToDate + " up-to-date, "
                    + needsMigration + " need migration, " + errors + " errors");

            if (errors > 0) {
                return 1;
            }
            return needsMigration > 0 ? 2 : 0;

        } catch (final Exception e) {
            System.err.println("Error: " + ErrorMessages.of(e));
            return 1;
        }
    }

    /**
     * Validates a single file against the target version.
     *
     * <p>This method performs the following steps:</p>
     * <ol>
     *   <li>Reads the file content as a string</li>
     *   <li>Parses the content using the format handler</li>
     *   <li>Extracts the version from the specified {@link #versionField}</li>
     *   <li>Compares the extracted version against the target version</li>
     *   <li>Checks that the migration would not stop in the middle of a fix</li>
     * </ol>
     *
     * <p>The method catches all exceptions, and an {@link OutOfMemoryError} or
     * {@link StackOverflowError} that one file causes, and returns an error result
     * rather than propagating them, allowing batch validation to continue even
     * when individual files fail.</p>
     *
     * @param <T>           the underlying data representation type (e.g., JsonElement, JsonNode)
     * @param file          the file to validate, must not be {@code null}
     * @param handler       the format handler for parsing, must not be {@code null}
     * @param bootstrap     the bootstrap that knows the registered fixes, must not be {@code null}
     * @param targetVersion the target version to compare against, must not be {@code null}
     * @return a {@link ValidationResult} indicating the file's status
     * @see #call()
     * @see VersionExtractor#extract(Object, de.splatgames.aether.datafixers.api.dynamic.DynamicOps, String)
     */
    @NotNull
    private <T> ValidationResult validateFile(@NotNull final File file,
                                              @NotNull final FormatHandler<T> handler,
                                              @NotNull final RecordingBootstrap bootstrap,
                                              @NotNull final DataVersion targetVersion) {
        try {
            final T data = handler.parse(InputFiles.read(file));

            final DataVersion fileVersion = VersionExtractor.extract(
                    data, handler.ops(),
                    Objects.requireNonNull(this.versionField, "--version-field has a default"));

            if (fileVersion.getVersion() >= targetVersion.getVersion()) {
                return new ValidationResult(ValidationStatus.UP_TO_DATE,
                        fileVersion.getVersion(), null);
            } else {
                final String cutFix = bootstrap.findCutFix(
                        Objects.requireNonNull(this.typeId, "--type is required"),
                        fileVersion.getVersion(), targetVersion.getVersion());
                if (cutFix != null) {
                    return new ValidationResult(ValidationStatus.ERROR, -1, cutFix);
                }
                return new ValidationResult(ValidationStatus.NEEDS_MIGRATION,
                        fileVersion.getVersion(), null);
            }
        } catch (final Exception | OutOfMemoryError | StackOverflowError e) {
            // Also a file that is too large or nested too deeply for this JVM: the files after it are still checked
            return new ValidationResult(ValidationStatus.ERROR, -1, ErrorMessages.of(e));
        }
    }

    /**
     * Enumeration of possible validation outcomes for a single file.
     *
     * <p>Each status corresponds to a specific output format and contributes
     * to the final exit code calculation.</p>
     *
     * @see ValidationResult
     */
    private enum ValidationStatus {
        /**
         * File is at or above the target version, no migration needed.
         *
         * <p>Output format: {@code OK: filename (vN)}</p>
         */
        UP_TO_DATE,

        /**
         * File is below the target version and requires migration.
         *
         * <p>Output format: {@code MIGRATE: filename (vN -> vM)}</p>
         */
        NEEDS_MIGRATION,

        /**
         * An error occurred while validating the file.
         *
         * <p>Output format: {@code ERROR: filename - message}</p>
         * <p>Common causes include: file not found, parse errors, missing version field.</p>
         */
        ERROR
    }

    /**
     * Holds the result of validating a single file.
     *
     * <p>This record captures the validation outcome including the status,
     * the detected version (if available), and any error message.</p>
     *
     * @param status  the validation status indicating the outcome
     * @param version the detected data version, or {@code -1} if an error occurred
     * @param message the error message if status is {@link ValidationStatus#ERROR},
     *                otherwise {@code null}
     * @see #validateFile(File, FormatHandler, RecordingBootstrap, DataVersion)
     * @see ValidationStatus
     */
    private record ValidationResult(@NotNull ValidationStatus status, int version, @Nullable String message) {
    }
}
