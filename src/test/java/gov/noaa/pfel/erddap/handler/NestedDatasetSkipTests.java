package gov.noaa.pfel.erddap.handler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cohort.array.StringArray;
import com.cohort.util.File2;
import gov.noaa.pfel.erddap.Erddap;
import gov.noaa.pfel.erddap.dataset.EDDGrid;
import gov.noaa.pfel.erddap.handlers.HandlerFactory;
import gov.noaa.pfel.erddap.handlers.SaxHandler;
import gov.noaa.pfel.erddap.handlers.SaxParsingContext;
import gov.noaa.pfel.erddap.handlers.TopLevelHandler;
import gov.noaa.pfel.erddap.util.EDStatic;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import javax.xml.parsers.SAXParserFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import testDataset.Initialization;

/**
 * Datasets nested in a parent (e.g. the children of an EDDGridSideBySide) must be loaded or skipped
 * with their parent, and must never be handled as top-level datasets.
 */
public class NestedDatasetSkipTests {

  private static Erddap erddap;
  private SaxParsingContext context;

  @BeforeAll
  static void initAll() throws Throwable {
    Initialization.edStatic();
    erddap = new Erddap();
  }

  @BeforeEach
  void init() {
    erddap.gridDatasetHashMap.clear();

    context = new SaxParsingContext();
    context.setNTryAndDatasets(new int[2]);
    context.setChangedDatasetIDs(new StringArray());
    context.setOrphanIDSet(new HashSet<>());
    context.setDatasetIDSet(new HashSet<>());
    context.setDuplicateDatasetIDs(new StringArray());
    context.setWarningsFromLoadDatasets(new StringBuilder());
    context.setDatasetsThatFailedToLoadSB(new StringBuilder());
    context.setFailedDatasetsWithErrorsSB(new StringBuilder());
    context.settUserHashMap(new HashMap<>());
    context.setMajorLoad(false);
    context.setErddap(erddap);
    context.setLastLuceneUpdate(System.currentTimeMillis());
    context.setDatasetsRegex(".*");
    context.setReallyVerbose(false);
  }

  /** Marks datasetID as already loaded and too young to need a reload. */
  private static void loadYoungDataset(String datasetID) {
    EDDGrid edd = mock(EDDGrid.class);
    when(edd.creationTimeMillis()).thenReturn(System.currentTimeMillis());
    when(edd.getReloadEveryNMinutes()).thenReturn(10080);
    erddap.gridDatasetHashMap.put(datasetID, edd);
  }

  private void parse(String datasetsXml) throws Exception {
    SAXParserFactory factory = SAXParserFactory.newInstance();
    factory.setNamespaceAware(true);
    SaxHandler saxHandler = new SaxHandler(context);
    saxHandler.setState(new TopLevelHandler(saxHandler, context));
    factory
        .newSAXParser()
        .parse(new ByteArrayInputStream(datasetsXml.getBytes(StandardCharsets.UTF_8)), saxHandler);
  }

  /** The datasetIDSet holds the IDs of every dataset that was handled as a top-level dataset. */
  private Set<String> topLevelDatasetIDs() {
    return context.getDatasetIDSet();
  }

  @Test
  void childrenOfSkippedParentAreNotLoadedAsTopLevelDatasets() throws Exception {
    loadYoungDataset("parent");
    loadYoungDataset("other");

    parse(
        """
        <erddapDatasets>
          <dataset type="EDDGridSideBySide" datasetID="parent">
            <dataset type="EDDGridFromNcFiles" datasetID="child1"><fileDir>x</fileDir></dataset>
            <dataset type="EDDGridLonPM180" datasetID="child2">
              <dataset type="EDDGridFromNcFiles" datasetID="grandchild"></dataset>
            </dataset>
            <dataset type="EDDGridFromNcFiles" datasetID="child3"><fileDir>x</fileDir></dataset>
          </dataset>
          <dataset type="EDDGridFromNcFiles" datasetID="other"><fileDir>x</fileDir></dataset>
        </erddapDatasets>
        """);

    assertEquals(Set.of("parent", "other"), topLevelDatasetIDs());
    assertEquals(2, context.getNTryAndDatasets()[1]);
    assertEquals("", context.getDatasetsThatFailedToLoadSB().toString());
  }

  @Test
  void siblingsOfInvalidChildAreNotLoadedAsTopLevelDatasets() throws Exception {
    loadYoungDataset("other");

    parse(
        """
        <erddapDatasets>
          <dataset type="EDDGridSideBySide" datasetID="parent">
            <dataset type="EDDTableFromNcFiles" datasetID="notAGrid"><fileDir>x</fileDir></dataset>
            <dataset type="EDDGridFromNcFiles" datasetID="sibling"><fileDir>x</fileDir></dataset>
          </dataset>
          <dataset type="EDDGridFromNcFiles" datasetID="other"><fileDir>x</fileDir></dataset>
        </erddapDatasets>
        """);

    assertEquals(Set.of("parent", "other"), topLevelDatasetIDs());
    assertEquals(2, context.getNTryAndDatasets()[1]);
  }

  @Test
  void siblingsOfChildWithUnknownTypeAreNotLoadedAsTopLevelDatasets() throws Exception {
    loadYoungDataset("other");

    try {
      parse(
          """
          <erddapDatasets>
            <dataset type="EDDGridSideBySide" datasetID="childlessParent">
              <dataset type="EDDGridNoSuchType" datasetID="unknown"><fileDir>x</fileDir></dataset>
              <dataset type="EDDGridFromNcFiles" datasetID="sibling" active="false"></dataset>
            </dataset>
            <dataset type="EDDGridFromNcFiles" datasetID="other"><fileDir>x</fileDir></dataset>
          </erddapDatasets>
          """);
    } finally {
      // A parent left without children requests its own reload by writing a flag file.
      File2.delete(EDStatic.config.fullResetFlagDirectory + "childlessParent");
    }

    assertEquals(Set.of("childlessParent", "other"), topLevelDatasetIDs());
    assertEquals(2, context.getNTryAndDatasets()[1]);
  }

  @Test
  void datasetsAfterDatasetWithInvalidAttributeAreStillTopLevelDatasets() throws Exception {
    loadYoungDataset("other1");
    loadYoungDataset("other2");

    parse(
        """
        <erddapDatasets>
          <dataset type="EDDGridFromNcFiles" datasetID="invalid">
            <addAttributes><att>an att without a name</att></addAttributes>
          </dataset>
          <dataset type="EDDGridFromNcFiles" datasetID="other1"><fileDir>x</fileDir></dataset>
          <dataset type="EDDGridFromNcFiles" datasetID="other2"><fileDir>x</fileDir></dataset>
        </erddapDatasets>
        """);

    assertEquals(Set.of("invalid", "other1", "other2"), topLevelDatasetIDs());
    assertEquals(3, context.getNTryAndDatasets()[1]);
  }

  @Test
  void datasetsAfterParentWithInvalidChildAreStillTopLevelDatasets() throws Exception {
    loadYoungDataset("other1");
    loadYoungDataset("other2");
    loadYoungDataset("other3");

    parse(
        """
        <erddapDatasets>
          <dataset type="EDDGridLonPM180" datasetID="lonParent">
            <dataset type="EDDGridFromNcFiles" datasetID="invalidChild">
              <addAttributes><att>an att without a name</att></addAttributes>
            </dataset>
          </dataset>
          <dataset type="EDDGridFromNcFiles" datasetID="other1"><fileDir>x</fileDir></dataset>
          <dataset type="EDDGridFromNcFiles" datasetID="other2"><fileDir>x</fileDir></dataset>
          <dataset type="EDDGridFromNcFiles" datasetID="other3"><fileDir>x</fileDir></dataset>
        </erddapDatasets>
        """);

    assertEquals(Set.of("lonParent", "other1", "other2", "other3"), topLevelDatasetIDs());
    assertEquals(4, context.getNTryAndDatasets()[1]);
  }

  @Test
  void nestedDatasetIsNotSkippedBecauseOfLoadedDatasetWithSameID() {
    loadYoungDataset("child");

    assertTrue(HandlerFactory.skipDataset("child", null, context, true));
    assertFalse(HandlerFactory.skipDataset("child", null, context, false));
  }

  @Test
  void nestedDatasetIsNotSkippedBecauseOfDatasetsRegex() {
    // a flag for the parent reloads with a regex that matches only the parent
    context.setDatasetsRegex("(parent)");

    assertTrue(HandlerFactory.skipDataset("child", null, context, true));
    assertFalse(HandlerFactory.skipDataset("child", null, context, false));
  }

  @Test
  void nestedDatasetIsSkippedWhenInactive() {
    assertTrue(HandlerFactory.skipDataset("child", "false", context, false));
    assertFalse(HandlerFactory.skipDataset("child", "true", context, false));
  }
}
