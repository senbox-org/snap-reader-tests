package org.esa.snap.gpt;

import com.bc.ceres.core.runtime.internal.IOHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.esa.snap.core.dataio.ProductIO;
import org.esa.snap.core.datamodel.Product;
import org.esa.snap.core.gpf.main.GPT;
import org.esa.snap.core.util.StringUtils;
import org.esa.snap.core.util.io.FileUtils;
import org.esa.snap.dataio.ContentAssert;
import org.esa.snap.dataio.ExpectedContent;
import org.esa.snap.dataio.ExpectedDataset;
import org.esa.snap.dataio.ProductReaderAcceptanceTest;
import org.esa.snap.lib.openjpeg.activator.OpenJPEGInstaller;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.ConsoleHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogManager;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.StreamHandler;

import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

/**
 * Created by jcoravu on 1/4/2020.
 */
public class RunGPTProductReaderTest {

    private static final String PROPERTY_NAME_LOG_FILE_PATH = "gpt.tests.log.file";
    private static final String PROPERTY_NAME_GPT_TEST_RESOURCES_FOLDER_PATH = "gpt.test.resources.dir";
    private static final String PROPERTY_NAME_GPT_SOURCE_PRODUCTS_FOLDER_PATH = "gpt.source.products.dir";
    private static final String PROPERTY_NAME_GPT_OUTPUT_PRODUCTS_FOLDER_PATH = "gpt.output.products.dir";
    private static final String PROPERTY_NAME_GPT_TEST_RESOURCE_FOLDER_NAME = "gpt.test.resource.dir.name";
    private static final String PROPERTY_NAME_GPT_TEST_RESOURCE_FILE_NAMES = "gpt.test.resource.file.names";
    private static final String PROPERTY_NAME_GRAPH_START_PATH_TO_REMOVE = "graph.start.path.to.remove";
    private static final String PROPERTY_NAME_FAIL_ON_MISSING_DATA = "gpt.tests.failOnMissingData";
    private static final String PROPERTY_NAME_FAIL_ON_EXCEPTION = "gpt.tests.failOnException";
    private static final String PROPERTY_NAME_LOG_EXCEPTION_STACK_TRACE = "gpt.tests.logExceptionStackTrace";

    private static Logger logger;

    @BeforeClass
    public static void initialize() throws Exception {
        initLogger();

        OpenJPEGInstaller.install();
    }

    /**
     * The required parameters to run the method:
     * -Dgpt.test.resources.dir=D:/snap-sources/master/snap-gpt-tests/gpt-tests-resources
     * -Dgpt.source.products.dir=Z:/TestingJUnitFiles
     * -Dgpt.output.products.dir=D:/test-gpt-output
     * -Dgpt.test.resource.dir.name=s2tbx
     *
     * Optional parameters:
     * -Dgpt.test.resource.file.names=AlosAV2ReaderTest.json,AlosAV2ReadOpPixelSubsetTest.json,AlosAV2ReadOpGeometrySubsetTest.json
     * -Dgraph.start.path.to.remove=s2tbx/
     * -Dgpt.tests.failOnMissingData=false
     * -Dgpt.tests.failOnException=false
     * -Dgpt.tests.logExceptionStackTrace=false
     *
     * @throws Exception
     */
    @Test
    public void testProcessFolder() throws Exception {
        String gptTestResourcesFolderPath = System.getProperty(PROPERTY_NAME_GPT_TEST_RESOURCES_FOLDER_PATH);
        String sourceProductsFolderPath = System.getProperty(PROPERTY_NAME_GPT_SOURCE_PRODUCTS_FOLDER_PATH);
        String outputProductsFolderPath = System.getProperty(PROPERTY_NAME_GPT_OUTPUT_PRODUCTS_FOLDER_PATH);
        String gptTestFolderName = System.getProperty(PROPERTY_NAME_GPT_TEST_RESOURCE_FOLDER_NAME);
        if (gptTestResourcesFolderPath == null || sourceProductsFolderPath == null
                || outputProductsFolderPath == null || gptTestFolderName == null) {

            assumeTrue("Missing properties", false);
        }
        String gptTestFileNames = System.getProperty(PROPERTY_NAME_GPT_TEST_RESOURCE_FILE_NAMES); // may be null
        String startPathToRemove = System.getProperty(PROPERTY_NAME_GRAPH_START_PATH_TO_REMOVE); // the start path may be null

        boolean failIfMissingSourceData = true;
        String failOnMissingDataValue = System.getProperty(PROPERTY_NAME_FAIL_ON_MISSING_DATA);
        if (failOnMissingDataValue != null) {
            failIfMissingSourceData = Boolean.parseBoolean(failOnMissingDataValue);
        }

        boolean failIfException = true;
        String failOnExceptionValue = System.getProperty(PROPERTY_NAME_FAIL_ON_EXCEPTION);
        if (failOnExceptionValue != null) {
            failIfException = Boolean.parseBoolean(failOnExceptionValue);
        }

        boolean logExceptionStackTrace = true;
        String logExceptionStackTraceValue = System.getProperty(PROPERTY_NAME_LOG_EXCEPTION_STACK_TRACE);
        if (logExceptionStackTraceValue != null) {
            logExceptionStackTrace = Boolean.parseBoolean(logExceptionStackTraceValue);
        }

        final Path gptTestResourcesFolder = Path.of(gptTestResourcesFolderPath);
        Path resourcesTestsFolder = gptTestResourcesFolder.resolve("tests");
        validateFolderOnDisk(resourcesTestsFolder);

        final Path sourceProductsFolder = Path.of(sourceProductsFolderPath);
        validateFolderOnDisk(sourceProductsFolder);

        final Path outputProductsFolder = Path.of(outputProductsFolderPath);
        if (Files.exists(outputProductsFolder)) {
            // the output folder exists and delete it
            FileUtils.deleteTree(outputProductsFolder);
            if (Files.exists(outputProductsFolder)) {
                throw new IllegalStateException("The output folder '" + outputProductsFolder.toAbsolutePath() + "' could not be deleted.");
            }
        }
        IOHelper.createDirectories(outputProductsFolder);
        boolean created = Files.exists(outputProductsFolder);
        if (!created) {
            throw new IllegalStateException("The output folder '" + outputProductsFolder.toAbsolutePath() + "' could not be created.");
        }

        final Path resourcesGraphsFolder = gptTestResourcesFolder.resolve("graphs");
        validateFolderOnDisk(resourcesGraphsFolder);

        final Path resourcesExpectedOutputsFolder = gptTestResourcesFolder.resolve("expectedOutputs");
        validateFolderOnDisk(resourcesExpectedOutputsFolder);

        final Path testFolder = resourcesTestsFolder.resolve(gptTestFolderName);
        validateFolderOnDisk(testFolder);

        String[] testFileNames;
        if (gptTestFileNames == null) {
            final Collection<String> files = IOHelper.list(testFolder);
            testFileNames = files == null ? new String[0] : files.toArray(new String[0]);
        } else {
            testFileNames = gptTestFileNames.split(",");
        }
        if (testFileNames.length == 0) {
            throw new IllegalArgumentException("The test file array is empty.");
        }

        logger.info("Test files from folder '" + testFolder.getFileName() + "'.");

        List<Throwable> assertErrors = new ArrayList();
        for (int k=0; k<testFileNames.length; k++) {
            if (k > 0) {
                logger.info(""); // write an empty line
            }
            String testingFileName = testFileNames[k].trim();
            if (StringUtils.isNullOrEmpty(testingFileName)) {
                throw new NullPointerException("The testing file name is null or empty.");
            }
            final Path testFile = testFolder.resolve(testingFileName);
            validateFileOnDisk(testFile);
            try {
                processFile(testFile, sourceProductsFolder, outputProductsFolder, resourcesGraphsFolder,
                            resourcesExpectedOutputsFolder, startPathToRemove, failIfMissingSourceData);
            } catch (Exception e) {
                if (failIfException) {
                    throw e;
                } else {
                    String message = "Failed to run the test file '" + testFile.getFileName() +"' from the folder '" + gptTestFolderName +"'.";
                    logException(message, e, logExceptionStackTrace);
                }
            } catch (AssertionError e) {
                assertErrors.add(e);
                String message = "Failed to test the values of the file '" + testFile.getFileName() +"' from the folder '" + gptTestFolderName +"'.";
                logException(message, e, logExceptionStackTrace);
            }
        }

        // check the errors
        if (assertErrors.size() > 0) {
            StringBuilder failMessage = new StringBuilder();
            for (int i=0; i<assertErrors.size(); i++) {
                if (i > 0) {
                    failMessage.append("\n");
                }
                failMessage.append(assertErrors.get(i).getMessage());
            }
            fail(failMessage.toString());
        }
    }

    private static void logException(String message, Throwable exception, boolean logExceptionStackTrace) {
        if (logExceptionStackTrace) {
            logger.log(Level.SEVERE, message, exception);
        } else {
            StringBuilder messageTrace = new StringBuilder(message);
            messageTrace.append("\n")
                    .append(extractExceptionMessage(exception, 2));
            logger.log(Level.SEVERE, messageTrace.toString());
        }
    }

    private static String extractExceptionMessage(Throwable exception, int elementCountToLog) {
        StringBuilder message = new StringBuilder();
        message.append(exception.getClass().getName())
                .append(": ")
                .append(exception.getMessage());
        StackTraceElement[] elements = exception.getStackTrace();
        if (elements != null && elements.length > 0) {
            for (int i=0; i<elementCountToLog && i<elements.length; i++) {
                message.append("\n\tat ")
                        .append(elements[i].getClassName())
                        .append(".")
                        .append(elements[i].getMethodName())
                        .append("(")
                        .append(elements[i].getFileName())
                        .append(":")
                        .append(elements[i].getLineNumber())
                        .append(")");
            }
        }
        return message.toString();
    }

    private static void processFile(Path testFile, Path sourceProductsFolder, Path outputProductsFolder,
                                    Path resourcesGraphsFolder, Path resourcesExpectedOutputsFolder,
                                    String startPathToRemove, boolean failIfMissingSourceData)
                                    throws Exception {

        logger.info("Test the file '" + testFile.getFileName() + "' from the folder '" + testFile.getParent()+"'.");

        ObjectMapper mapper = new ObjectMapper();
        InputGraphData[] inputGraphData = mapper.readValue(Files.newBufferedReader(testFile), InputGraphData[].class);

        for (int i = 0; i < inputGraphData.length; i++) {

            logger.info("Run GPT for id '" + inputGraphData[i].getId() + "' using the graph '" + inputGraphData[i].getGraphPath() + "'.");

            boolean canContinue = true;
            Map<String, String> gptGraphParameters = new HashMap();
            for (Map.Entry<String, String> entry : inputGraphData[i].getInputs().entrySet()) {
                String parameterValue = entry.getValue();
                if (startPathToRemove != null && parameterValue.startsWith(startPathToRemove)) {
                    parameterValue = parameterValue.substring(startPathToRemove.length());
                }
                final Path sourceProductFile = sourceProductsFolder.resolve(parameterValue);
                if (!Files.exists(sourceProductFile)) {
                    String message = "The source product file '" + sourceProductFile.toAbsolutePath()+"' does not exist.";
                    if (failIfMissingSourceData) {
                        throw new FileNotFoundException(message);
                    } else {
                        canContinue = false;
                        logger.log(Level.SEVERE, message);
                    }
                }
                gptGraphParameters.put(entry.getKey(), sourceProductFile.toAbsolutePath().toString());
            }
            if (!canContinue) {
                continue;
            }
            for (Map.Entry<String, String> entry : inputGraphData[i].getParameters().entrySet()) {
                gptGraphParameters.put(entry.getKey(), entry.getValue());
            }

            Map<String, String>[] outputParametersArray = inputGraphData[i].getOutputs();
            if (outputParametersArray.length > 1) {
                throw new IllegalStateException("The output count must be 1.");
            }
            Map<String, String> outputParameters = outputParametersArray[0];
            String parameterValue = outputParameters.get("parameter");
            if (StringUtils.isNullOrEmpty(parameterValue)) {
                throw new NullPointerException("The parameter value is null or empty.");
            }
            String outputNameValue = outputParameters.get("outputName");
            if (StringUtils.isNullOrEmpty(outputNameValue)) {
                throw new NullPointerException("The output name value is null or empty.");
            }
            String expectedValuesRelativeFilePath = outputParameters.get("expected");
            if (StringUtils.isNullOrEmpty(expectedValuesRelativeFilePath)) {
                throw new NullPointerException("The expected relative file path is null or empty.");
            }

            final Path outputFolder = outputProductsFolder.resolve(inputGraphData[i].getId());
            final Path outputProductFolder = outputFolder.resolve(outputNameValue);
            gptGraphParameters.put(parameterValue, outputProductFolder.toAbsolutePath().toString());

            final Path graphFile = resourcesGraphsFolder.resolve(inputGraphData[i].getGraphPath());
            validateFileOnDisk(graphFile);

            runGPT(graphFile, gptGraphParameters);

            final Path productFile = outputFolder.resolve(outputNameValue + ".dim");
            Product product = ProductIO.readProduct(productFile);
            if (product == null) {
                String message = "The product can not be read from file '" + productFile.toAbsolutePath()+"' does not exist.";
                if (failIfMissingSourceData) {
                    throw new FileNotFoundException(message);
                } else {
                    logger.log(Level.SEVERE, message);
                    continue;
                }
            } else {
                final Path expectedValuesFile = resourcesExpectedOutputsFolder.resolve(expectedValuesRelativeFilePath);
                ExpectedDataset expectedDataset = mapper.readValue(Files.newBufferedReader(expectedValuesFile), ExpectedDataset.class);
                StringBuilder assertMessagePrefix = new StringBuilder();
                assertMessagePrefix.append("Test file '")
                        .append(testFile.getFileName())
                        .append("', id '")
                        .append(inputGraphData[i].getId())
                        .append("', output name '")
                        .append(outputNameValue)
                        .append("': ");
                assertExpectedContent(product, expectedDataset.getExpectedContent(), assertMessagePrefix.toString());
            }
        }
    }

    private static void runGPT(Path graphFile, Map<String, String> gptGraphParameters) throws Exception {
        String[] args = new String[gptGraphParameters.size() + 1];
        args[0] = graphFile.toAbsolutePath().toString();
        int index = 1;
        for (Map.Entry<String, String> entry : gptGraphParameters.entrySet()) {
            args[index++] = "-P"+entry.getKey()+"="+entry.getValue();
        }

        PrintStream original = System.out;
        PrintStream emptyOutputPrintStream = new PrintStream(new OutputStream() {
            @Override
            public void write(int b) {
                // do nothing
            }
        });
        System.setOut(emptyOutputPrintStream);
        try {
            GPT.run(args);
        } finally {
            System.setOut(original);
        }
    }

    private static void assertExpectedContent(Product product, ExpectedContent expectedContent, String productId) throws IOException {
        ContentAssert contentAssert = new ContentAssert(expectedContent, productId, product);
        contentAssert.assertProductContent();
    }

    private static void initLogger() throws Exception {
        // Suppress ugly (and harmless) JAI error messages saying that a JAI is going to continue in pure Java mode.
        System.setProperty("com.sun.media.jai.disableMediaLib", "true");  // disable native libraries for JAI

        logger = Logger.getLogger(ProductReaderAcceptanceTest.class.getSimpleName());
        removeRootLogHandler();
        ConsoleHandler consoleHandler = new ConsoleHandler();
        consoleHandler.setFormatter(new CustomLogFormatter());
        logger.addHandler(consoleHandler);
        String logFilePath = System.getProperty(PROPERTY_NAME_LOG_FILE_PATH);
        if (logFilePath != null) {
            final Path logFile = Path.of(logFilePath);
            final OutputStream fos = Files.newOutputStream(logFile);
            StreamHandler streamHandler = new StreamHandler(fos, new CustomLogFormatter());
            logger.addHandler(streamHandler);
        }
    }

    private static void removeRootLogHandler() {
        Logger rootLogger = LogManager.getLogManager().getLogger("");
        Handler[] handlers = rootLogger.getHandlers();
        for (Handler handler : handlers) {
            rootLogger.removeHandler(handler);
        }
    }

    private static void validateFolderOnDisk(Path folderToValidate) throws FileNotFoundException, NotDirectoryException {
        if (Files.exists(folderToValidate)) {
            if (!Files.isDirectory(folderToValidate)) {
                throw new NotDirectoryException("The path '" + folderToValidate.toAbsolutePath()+"' exists and it does not represent a folder.");
            }
        } else {
            throw new FileNotFoundException("The folder '" + folderToValidate.toAbsolutePath()+"' does not exist.");
        }
    }

    private static void validateFileOnDisk(Path fileToValidate) throws FileNotFoundException, NotDirectoryException {
        if (Files.exists(fileToValidate)) {
            if (!Files.isRegularFile(fileToValidate)) {
                throw new NotDirectoryException("The path '" + fileToValidate.toAbsolutePath()+"' exists and it does not represent a file.");
            }
        } else {
            throw new FileNotFoundException("The file '" + fileToValidate.toAbsolutePath()+"' does not exist.");
        }
    }

    private static class CustomLogFormatter extends Formatter {

        private final static String LINE_SEPARATOR = System.getProperty("line.separator", "\r\n");

        @Override
        public synchronized String format(LogRecord record) {
            StringBuilder sb = new StringBuilder();
            String message = formatMessage(record);
            sb.append(record.getLevel().getName());
            sb.append(": ");
            sb.append(message);
            sb.append(LINE_SEPARATOR);
            if (record.getThrown() != null) {
                StringWriter sw = new StringWriter();
                PrintWriter pw = new PrintWriter(sw);
                record.getThrown().printStackTrace(pw);
                pw.close();
                sb.append(sw.toString());
            }
            return sb.toString();
        }
    }

    private static class InputGraphData {

        private String id;
        private String author;
        private String description;
        private String frequency;
        private String graphPath;
        private Map<String, String> inputs;
        private Map<String, String> parameters;
        private Map<String, String>[] outputs;

        public InputGraphData() {
        }

        public Map<String, String> getParameters() {
            return parameters;
        }

        public void setParameters(Map<String, String> parameters) {
            this.parameters = parameters;
        }

        public Map<String, String>[] getOutputs() {
            return outputs;
        }

        public void setOutputs(Map<String, String>[] outputs) {
            this.outputs = outputs;
        }

        public String getId() {
            return id;
        }

        public String getAuthor() {
            return author;
        }

        public String getDescription() {
            return description;
        }

        public String getFrequency() {
            return frequency;
        }

        public String getGraphPath() {
            return graphPath;
        }

        public Map<String, String> getInputs() {
            return inputs;
        }

        public void setId(String id) {
            this.id = id;
        }

        public void setAuthor(String author) {
            this.author = author;
        }

        public void setDescription(String description) {
            this.description = description;
        }

        public void setFrequency(String frequency) {
            this.frequency = frequency;
        }

        public void setGraphPath(String graphPath) {
            this.graphPath = graphPath;
        }

        public void setInputs(Map<String, String> inputs) {
            this.inputs = inputs;
        }
    }
}
