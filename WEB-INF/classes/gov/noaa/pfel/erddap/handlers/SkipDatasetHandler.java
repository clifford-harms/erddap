package gov.noaa.pfel.erddap.handlers;

import org.xml.sax.Attributes;
import org.xml.sax.SAXException;

public class SkipDatasetHandler extends StateWithParent {
  // Number of nested <dataset> elements currently open inside the dataset being skipped.
  private int nestedDatasets = 0;

  public SkipDatasetHandler(SaxHandler saxHandler, State completeState) {
    super(saxHandler, completeState);
  }

  @Override
  public void startElement(String uri, String localName, String qName, Attributes attributes) {
    if (localName.equals("dataset")) {
      nestedDatasets++;
    }
  }

  @Override
  public void characters(char[] ch, int start, int length) throws SAXException {}

  @Override
  public void endElement(String uri, String localName, String qName) {
    if (localName.equals("dataset")) {
      if (nestedDatasets > 0) {
        nestedDatasets--;
      } else {
        saxHandler.setState(this.completeState);
      }
    }
  }
}
