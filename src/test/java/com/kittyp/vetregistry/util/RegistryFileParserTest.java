package com.kittyp.vetregistry.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;

import com.kittyp.common.exception.CustomException;
import com.kittyp.vetregistry.dto.VetRegistryModels.OfficialStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncCandidateRow;

class RegistryFileParserTest {

    @Test
    void parsesCsvWithBomQuotesAndIgnoresPiiColumns() {
        String csv = "\uFEFFid,registrationNo,fullName,regType,Registration_status,emailId,mobileNo,permanentAddress\n"
                + "42,MSVC-10884,\"NITURE, SUMEDH SANJAY\",new,Valid,secret@example.com,9999999999,Pune\n"
                + "43,MSVC-200,\"PATIL PRIYA\",provisional,Valid,p@example.com,8888888888,Mumbai\n";

        List<SyncCandidateRow> rows = RegistryFileParser.parse(
                new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)), "msvc_export.csv");

        assertEquals(2, rows.size());
        assertEquals("MSVC-10884", rows.get(0).registrationNumberRaw());
        assertEquals("NITURE, SUMEDH SANJAY", rows.get(0).registeredNameRaw());
        assertEquals("new", rows.get(0).registrationCategory());
        assertEquals("Valid", rows.get(0).officialStatusRaw());
        assertEquals("42", rows.get(0).sourceRecordId());
        assertEquals(OfficialStatus.PROVISIONAL, rows.get(1).officialStatusOverride());
    }

    @Test
    void parsesSyntheticXlsxWithSharedStrings() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(baos)) {
            zip.putNextEntry(new ZipEntry("xl/sharedStrings.xml"));
            zip.write("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <si><t>registration_no</t></si>
                      <si><t>full_name</t></si>
                      <si><t>status</t></si>
                      <si><t>MSVC-501</t></si>
                      <si><t>DESHMUKH SHARAD</t></si>
                      <si><t>Active</t></si>
                    </sst>
                    """.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();

            zip.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            zip.write("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheetData>
                        <row r="1">
                          <c r="A1" t="s"><v>0</v></c>
                          <c r="B1" t="s"><v>1</v></c>
                          <c r="C1" t="s"><v>2</v></c>
                        </row>
                        <row r="2">
                          <c r="A2" t="s"><v>3</v></c>
                          <c r="B2" t="s"><v>4</v></c>
                          <c r="C2" t="s"><v>5</v></c>
                        </row>
                      </sheetData>
                    </worksheet>
                    """.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }

        List<SyncCandidateRow> rows = RegistryFileParser.parse(
                new ByteArrayInputStream(baos.toByteArray()), "records.xlsx");

        assertEquals(1, rows.size());
        assertEquals("MSVC-501", rows.get(0).registrationNumberRaw());
        assertEquals("DESHMUKH SHARAD", rows.get(0).registeredNameRaw());
        assertEquals("Active", rows.get(0).officialStatusRaw());
    }

    @Test
    void rejectsMissingRequiredColumnsAndUnsupportedExtensions() {
        String badCsv = "email,mobile\na@b.com,123\n";
        assertThrows(CustomException.class, () -> RegistryFileParser.parse(
                new ByteArrayInputStream(badCsv.getBytes(StandardCharsets.UTF_8)), "bad.csv"));

        assertThrows(CustomException.class, () -> RegistryFileParser.parse(
                new ByteArrayInputStream("hi".getBytes(StandardCharsets.UTF_8)), "data.pdf"));
        assertTrue(true);
    }
}
