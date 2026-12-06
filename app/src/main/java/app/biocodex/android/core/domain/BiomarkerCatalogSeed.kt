package app.biocodex.android.core.domain

import app.biocodex.android.core.database.BiomarkerDefinitionEntity

data class LabPanelTemplate(
    val id: String,
    val name: String,
    val subtitle: String,
    val biomarkerIds: List<String>
)

/**
 * Curated offline clinical catalog of 156 biomarkers across 12 medical categories with LOINC codes,
 * aliases, exact molecular-weight US <-> SI conversion factors, HbA1c non-linear offset, and
 * sex-specific clinical reference defaults.
 */
object BiomarkerCatalogSeed {

    private fun b(
        id: String,
        name: String,
        cat: String,
        loinc: String,
        us: String,
        si: String,
        factor: Double = 1.0,
        precision: Int = 2,
        mLow: Double? = null,
        mHigh: Double? = null,
        fLow: Double? = mLow,
        fHigh: Double? = mHigh,
        aliases: List<String> = emptyList(),
        offset: Double = 0.0
    ): BiomarkerDefinitionEntity {
        val aliasJson = aliases.joinToString(prefix = "[", postfix = "]") {
            "\"${it.replace("\"", "\\\"")}\""
        }
        return BiomarkerDefinitionEntity(
            id = id,
            name = name,
            aliasesJson = aliasJson,
            loincCode = loinc,
            category = cat,
            canonicalUnit = si,
            usUnit = us,
            siUnit = si,
            usToSiFactor = factor,
            conversionOffset = offset,
            decimalPrecision = precision,
            defaultMaleLowUs = mLow,
            defaultMaleHighUs = mHigh,
            defaultFemaleLowUs = fLow,
            defaultFemaleHighUs = fHigh,
            isCustom = false
        )
    }

    val panelTemplates: List<LabPanelTemplate> = listOf(
        LabPanelTemplate(
            id = "panel_cbc",
            name = "Complete Blood Count (CBC)",
            subtitle = "WBC, RBC, Hemoglobin, Hematocrit, MCV, Platelets & Diff",
            biomarkerIds = listOf("wbc", "rbc", "hemoglobin", "hematocrit", "mcv", "mch", "mchc", "rdw", "platelets", "neutrophils_pct", "lymphocytes_pct")
        ),
        LabPanelTemplate(
            id = "panel_cmp",
            name = "Comprehensive Metabolic Panel (CMP)",
            subtitle = "Glucose, Renal, Electrolytes, Proteins & Liver Enzymes",
            biomarkerIds = listOf("glucose_fasting", "bun", "creatinine", "egfr", "sodium", "potassium", "chloride", "co2_bicarb", "calcium_total", "protein_total", "albumin", "bilirubin_total", "alk_phos", "ast", "alt")
        ),
        LabPanelTemplate(
            id = "panel_lipid",
            name = "Lipid & Cardiovascular Panel",
            subtitle = "Total Cholesterol, LDL, HDL, Triglycerides, ApoB, Lp(a)",
            biomarkerIds = listOf("chol_total", "ldl_c", "hdl_c", "triglycerides", "non_hdl_c", "apob", "lpa", "hs_crp")
        ),
        LabPanelTemplate(
            id = "panel_thyroid",
            name = "Full Thyroid Panel",
            subtitle = "TSH, Free T4, Free T3, Reverse T3, TPO & Tg Antibodies",
            biomarkerIds = listOf("tsh", "free_t4", "free_t3", "total_t4", "reverse_t3", "tpo_ab", "tg_ab")
        ),
        LabPanelTemplate(
            id = "panel_iron",
            name = "Iron & Anemia Studies",
            subtitle = "Ferritin, Serum Iron, TIBC, Transferrin Saturation, B12, Folate",
            biomarkerIds = listOf("ferritin", "iron_serum", "tibc", "transferrin_sat", "vitamin_b12", "folate")
        ),
        LabPanelTemplate(
            id = "panel_glycemic",
            name = "Glycemic & Metabolic Health",
            subtitle = "HbA1c, Fasting Glucose, Fasting Insulin, C-Peptide, Uric Acid",
            biomarkerIds = listOf("hba1c", "glucose_fasting", "insulin_fasting", "c_peptide", "uric_acid")
        ),
        LabPanelTemplate(
            id = "panel_vitamins",
            name = "Vitamins & Micronutrients",
            subtitle = "Vitamin D, B12, Folate, Magnesium, Zinc, Copper, Selenium",
            biomarkerIds = listOf("vitamin_d_25oh", "vitamin_b12", "folate", "magnesium_serum", "magnesium_rbc", "zinc", "copper", "selenium")
        ),
        LabPanelTemplate(
            id = "panel_hormones",
            name = "Endocrine & Hormone Panel",
            subtitle = "Cortisol, Total/Free Testosterone, Estradiol, Progesterone, DHEA-S",
            biomarkerIds = listOf("cortisol_am", "testosterone_total", "testosterone_free", "estradiol", "progesterone", "dhea_s", "shbg", "lh", "fsh", "prolactin")
        )
    )

    val allDefinitions: List<BiomarkerDefinitionEntity> by lazy {
        listOf(
            // 1. CBC (18)
            b("wbc", "White Blood Cells (WBC)", "CBC", "6690-2", "K/uL", "10^9/L", 1.0, 2, 4.0, 10.5, 4.0, 10.5, listOf("WBC", "Leukocytes", "White Blood Count")),
            b("rbc", "Red Blood Cells (RBC)", "CBC", "789-8", "M/uL", "10^12/L", 1.0, 2, 4.5, 5.9, 4.1, 5.1, listOf("RBC", "Erythrocytes")),
            b("hemoglobin", "Hemoglobin (Hgb)", "CBC", "718-7", "g/dL", "g/L", 10.0, 1, 13.5, 17.5, 12.0, 15.5, listOf("Hgb", "Hb", "Haemoglobin")),
            b("hematocrit", "Hematocrit (Hct)", "CBC", "4544-3", "%", "L/L", 0.01, 1, 41.0, 50.0, 36.0, 44.0, listOf("Hct", "PCV")),
            b("mcv", "MCV (Mean Corpuscular Volume)", "CBC", "787-2", "fL", "fL", 1.0, 1, 80.0, 100.0, 80.0, 100.0, listOf("MCV")),
            b("mch", "MCH", "CBC", "785-6", "pg", "pg", 1.0, 1, 27.0, 33.0, 27.0, 33.0, listOf("MCH", "Mean Corpuscular Hemoglobin")),
            b("mchc", "MCHC", "CBC", "786-4", "g/dL", "g/L", 10.0, 1, 32.0, 36.0, 32.0, 36.0, listOf("MCHC")),
            b("rdw", "RDW-CV", "CBC", "788-0", "%", "%", 1.0, 1, 11.5, 14.5, 11.5, 14.5, listOf("RDW", "Red Cell Distribution Width")),
            b("platelets", "Platelets (PLT)", "CBC", "777-3", "K/uL", "10^9/L", 1.0, 0, 150.0, 400.0, 150.0, 400.0, listOf("PLT", "Thrombocytes")),
            b("mpv", "Mean Platelet Volume (MPV)", "CBC", "32623-1", "fL", "fL", 1.0, 1, 7.5, 11.5, 7.5, 11.5, listOf("MPV")),
            b("neutrophils_pct", "Neutrophils %", "CBC", "770-8", "%", "%", 1.0, 1, 40.0, 70.0, 40.0, 70.0, listOf("Neut%", "Neutrophils")),
            b("neutrophils_abs", "Neutrophils (Absolute)", "CBC", "751-8", "K/uL", "10^9/L", 1.0, 2, 1.8, 7.5, 1.8, 7.5, listOf("ANC", "Absolute Neutrophils")),
            b("lymphocytes_pct", "Lymphocytes %", "CBC", "736-9", "%", "%", 1.0, 1, 20.0, 40.0, 20.0, 40.0, listOf("Lymph%", "Lymphocytes")),
            b("lymphocytes_abs", "Lymphocytes (Absolute)", "CBC", "731-0", "K/uL", "10^9/L", 1.0, 2, 1.0, 4.0, 1.0, 4.0, listOf("ALC", "Absolute Lymphocytes")),
            b("monocytes_pct", "Monocytes %", "CBC", "5905-5", "%", "%", 1.0, 1, 2.0, 8.0, 2.0, 8.0, listOf("Mono%", "Monocytes")),
            b("eosinophils_pct", "Eosinophils %", "CBC", "713-8", "%", "%", 1.0, 1, 0.0, 4.0, 0.0, 4.0, listOf("Eos%", "Eosinophils")),
            b("basophils_pct", "Basophils %", "CBC", "706-2", "%", "%", 1.0, 1, 0.0, 1.5, 0.0, 1.5, listOf("Baso%", "Basophils")),
            b("reticulocytes", "Reticulocytes %", "CBC", "4679-7", "%", "%", 1.0, 2, 0.5, 2.0, 0.5, 2.0, listOf("Retic", "Reticulocyte Count")),

            // 2. CMP & Metabolic (18)
            b("glucose_fasting", "Glucose (Fasting)", "Metabolic", "1558-6", "mg/dL", "mmol/L", 0.0555, 1, 70.0, 99.0, 70.0, 99.0, listOf("Glucose", "Fasting Glucose", "Blood Sugar", "FBS")),
            b("hba1c", "HbA1c (Glycated Hemoglobin)", "Metabolic", "4548-4", "%", "mmol/mol", 10.929, 1, 4.0, 5.6, 4.0, 5.6, listOf("A1C", "Hemoglobin A1c", "Glycated Hemoglobin"), offset = -2.15),
            b("insulin_fasting", "Insulin (Fasting)", "Metabolic", "20448-7", "uIU/mL", "pmol/L", 6.945, 1, 2.6, 24.9, 2.6, 24.9, listOf("Fasting Insulin", "Serum Insulin")),
            b("c_peptide", "C-Peptide", "Metabolic", "1986-9", "ng/mL", "nmol/L", 0.331, 2, 0.8, 3.85, 0.8, 3.85, listOf("C Peptide")),
            b("fructosamine", "Fructosamine", "Metabolic", "15069-8", "umol/L", "umol/L", 1.0, 0, 200.0, 285.0, 200.0, 285.0, listOf("Glycated Serum Protein")),
            b("uric_acid", "Uric Acid", "Metabolic", "3084-1", "mg/dL", "umol/L", 59.48, 1, 3.5, 7.2, 2.6, 6.0, listOf("Urate", "Serum Uric Acid")),
            b("lactate", "Lactate (Venous)", "Metabolic", "2524-7", "mg/dL", "mmol/L", 0.111, 2, 4.5, 19.8, 4.5, 19.8, listOf("Lactic Acid")),
            b("protein_total", "Total Protein", "Metabolic", "2885-2", "g/dL", "g/L", 10.0, 1, 6.0, 8.3, 6.0, 8.3, listOf("Serum Protein")),
            b("albumin", "Albumin", "Metabolic", "1751-7", "g/dL", "g/L", 10.0, 1, 3.5, 5.0, 3.5, 5.0, listOf("Serum Albumin")),
            b("globulin", "Globulin (Calculated)", "Metabolic", "10834-0", "g/dL", "g/L", 10.0, 1, 2.0, 3.5, 2.0, 3.5, listOf("Total Globulin")),
            b("ag_ratio", "Albumin / Globulin Ratio", "Metabolic", "1759-0", "ratio", "ratio", 1.0, 2, 1.1, 2.5, 1.1, 2.5, listOf("A/G Ratio")),
            b("calcium_total", "Calcium (Total)", "Metabolic", "17861-6", "mg/dL", "mmol/L", 0.2495, 2, 8.6, 10.3, 8.6, 10.3, listOf("Serum Calcium", "Ca")),
            b("calcium_ionized", "Calcium (Ionized)", "Metabolic", "1994-3", "mg/dL", "mmol/L", 0.2495, 2, 4.5, 5.3, 4.5, 5.3, listOf("Free Calcium", "iCa")),
            b("phosphorus", "Phosphorus (Phosphate)", "Metabolic", "2777-1", "mg/dL", "mmol/L", 0.3229, 2, 2.5, 4.5, 2.5, 4.5, listOf("Phosphate", "Inorganic Phosphorus")),
            b("co2_bicarb", "CO2 (Bicarbonate)", "Metabolic", "2028-9", "mEq/L", "mmol/L", 1.0, 0, 22.0, 29.0, 22.0, 29.0, listOf("Bicarbonate", "HCO3", "Carbon Dioxide")),
            b("anion_gap", "Anion Gap", "Metabolic", "33037-3", "mEq/L", "mmol/L", 1.0, 0, 8.0, 16.0, 8.0, 16.0, listOf("AG")),
            b("beta_hydroxybutyrate", "Beta-Hydroxybutyrate", "Metabolic", "53061-8", "mg/dL", "mmol/L", 0.096, 2, 0.2, 2.8, 0.2, 2.8, listOf("Ketones", "BHB")),
            b("adiponectin", "Adiponectin", "Metabolic", "35668-3", "ug/mL", "mg/L", 1.0, 1, 5.0, 30.0, 5.0, 30.0, listOf("Serum Adiponectin")),

            // 3. Lipids & Cardiovascular (14)
            b("chol_total", "Total Cholesterol", "Lipids", "2093-3", "mg/dL", "mmol/L", 0.02586, 1, 125.0, 200.0, 125.0, 200.0, listOf("Cholesterol", "TC")),
            b("ldl_c", "LDL Cholesterol", "Lipids", "13457-7", "mg/dL", "mmol/L", 0.02586, 1, 0.0, 100.0, 0.0, 100.0, listOf("LDL", "LDL-C", "Low Density Lipoprotein")),
            b("hdl_c", "HDL Cholesterol", "Lipids", "2085-9", "mg/dL", "mmol/L", 0.02586, 1, 40.0, 90.0, 50.0, 95.0, listOf("HDL", "HDL-C", "High Density Lipoprotein")),
            b("triglycerides", "Triglycerides", "Lipids", "2571-8", "mg/dL", "mmol/L", 0.01129, 1, 0.0, 150.0, 0.0, 150.0, listOf("TG", "Trigs")),
            b("non_hdl_c", "Non-HDL Cholesterol", "Lipids", "43396-1", "mg/dL", "mmol/L", 0.02586, 1, 0.0, 130.0, 0.0, 130.0, listOf("Non-HDL")),
            b("vldl_c", "VLDL Cholesterol", "Lipids", "13458-5", "mg/dL", "mmol/L", 0.02586, 1, 5.0, 30.0, 5.0, 30.0, listOf("VLDL")),
            b("apob", "Apolipoprotein B (ApoB)", "Lipids", "1884-6", "mg/dL", "g/L", 0.01, 1, 50.0, 90.0, 50.0, 90.0, listOf("Apo B", "ApoB-100")),
            b("apoa1", "Apolipoprotein A1 (ApoA1)", "Lipids", "1869-7", "mg/dL", "g/L", 0.01, 1, 120.0, 180.0, 130.0, 200.0, listOf("Apo A-1")),
            b("lpa", "Lipoprotein(a) [Lp(a)]", "Lipids", "43583-4", "mg/dL", "nmol/L", 2.4, 1, 0.0, 30.0, 0.0, 30.0, listOf("Lp(a)", "Lipoprotein a")),
            b("ldl_p", "LDL Particle Number (LDL-P)", "Lipids", "54435-3", "nmol/L", "nmol/L", 1.0, 0, 0.0, 1000.0, 0.0, 1000.0, listOf("LDL-P")),
            b("homocysteine", "Homocysteine", "Lipids", "13965-9", "umol/L", "umol/L", 1.0, 1, 5.0, 15.0, 5.0, 15.0, listOf("Hcy", "Total Homocysteine")),
            b("nt_probnp", "NT-proBNP", "Lipids", "33762-6", "pg/mL", "ng/L", 1.0, 0, 0.0, 125.0, 0.0, 125.0, listOf("proBNP", "Brain Natriuretic Peptide")),
            b("troponin_i", "High-Sensitivity Troponin I", "Lipids", "89579-7", "ng/L", "ng/L", 1.0, 1, 0.0, 19.0, 0.0, 14.0, listOf("hs-TnI", "Troponin")),
            b("omega3_index", "Omega-3 Index", "Lipids", "82807-9", "%", "%", 1.0, 1, 4.0, 12.0, 4.0, 12.0, listOf("EPA+DHA")),

            // 4. Thyroid (11)
            b("tsh", "TSH (Thyroid Stimulating Hormone)", "Thyroid", "3016-3", "mIU/L", "mIU/L", 1.0, 2, 0.45, 4.50, 0.45, 4.50, listOf("TSH", "Thyrotropin", "uIU/mL")),
            b("free_t4", "Free T4 (Thyroxine)", "Thyroid", "3024-7", "ng/dL", "pmol/L", 12.87, 2, 0.82, 1.77, 0.82, 1.77, listOf("FT4", "Free Thyroxine")),
            b("free_t3", "Free T3 (Triiodothyronine)", "Thyroid", "3051-0", "pg/mL", "pmol/L", 1.536, 2, 2.0, 4.4, 2.0, 4.4, listOf("FT3", "Free Triiodothyronine")),
            b("total_t4", "Total T4", "Thyroid", "3026-2", "ug/dL", "nmol/L", 12.87, 1, 4.5, 12.0, 4.5, 12.0, listOf("T4", "Thyroxine")),
            b("total_t3", "Total T3", "Thyroid", "3053-6", "ng/dL", "nmol/L", 0.01536, 1, 71.0, 180.0, 71.0, 180.0, listOf("T3", "Triiodothyronine")),
            b("reverse_t3", "Reverse T3 (rT3)", "Thyroid", "3052-8", "ng/dL", "nmol/L", 0.01536, 1, 9.2, 24.1, 9.2, 24.1, listOf("rT3")),
            b("tpo_ab", "Thyroid Peroxidase Ab (TPO)", "Thyroid", "8099-4", "IU/mL", "kIU/L", 1.0, 1, 0.0, 34.0, 0.0, 34.0, listOf("Anti-TPO", "TPOAb", "TPO Antibodies")),
            b("tg_ab", "Thyroglobulin Antibodies (TgAb)", "Thyroid", "56536-6", "IU/mL", "kIU/L", 1.0, 1, 0.0, 0.9, 0.0, 0.9, listOf("TgAb", "Anti-Tg")),
            b("thyroglobulin", "Thyroglobulin (Tg)", "Thyroid", "3013-0", "ng/mL", "ug/L", 1.0, 1, 1.5, 38.5, 1.5, 38.5, listOf("Tg")),
            b("trab", "TSH Receptor Antibody (TRAb)", "Thyroid", "5385-0", "IU/L", "IU/L", 1.0, 2, 0.0, 1.75, 0.0, 1.75, listOf("TSI", "TRAb")),
            b("calcitonin", "Calcitonin", "Thyroid", "1992-7", "pg/mL", "ng/L", 1.0, 1, 0.0, 8.4, 0.0, 5.0, listOf("Serum Calcitonin")),

            // 5. Iron & Anemia (11)
            b("ferritin", "Ferritin", "Iron & Anemia", "2276-4", "ng/mL", "ug/L", 1.0, 1, 30.0, 400.0, 15.0, 150.0, listOf("Serum Ferritin")),
            b("iron_serum", "Iron (Serum)", "Iron & Anemia", "2498-4", "ug/dL", "umol/L", 0.179, 1, 65.0, 175.0, 50.0, 170.0, listOf("Serum Iron", "Fe")),
            b("tibc", "TIBC (Total Iron Binding Capacity)", "Iron & Anemia", "2500-7", "ug/dL", "umol/L", 0.179, 0, 250.0, 450.0, 250.0, 450.0, listOf("TIBC", "Iron Binding Capacity")),
            b("uibc", "UIBC", "Iron & Anemia", "2501-5", "ug/dL", "umol/L", 0.179, 0, 111.0, 343.0, 111.0, 343.0, listOf("Unsaturated Iron Binding Capacity")),
            b("transferrin_sat", "Transferrin Saturation (TSAT)", "Iron & Anemia", "2502-3", "%", "%", 1.0, 1, 20.0, 50.0, 15.0, 50.0, listOf("TSAT", "Iron Saturation", "% Saturation")),
            b("transferrin", "Transferrin", "Iron & Anemia", "3034-6", "mg/dL", "g/L", 0.01, 1, 200.0, 360.0, 200.0, 360.0, listOf("Serum Transferrin")),
            b("soluble_tfr", "Soluble Transferrin Receptor", "Iron & Anemia", "30248-9", "mg/L", "mg/L", 1.0, 2, 1.8, 4.6, 1.8, 4.6, listOf("sTfR")),
            b("haptoglobin", "Haptoglobin", "Iron & Anemia", "4542-7", "mg/dL", "g/L", 0.01, 0, 30.0, 200.0, 30.0, 200.0, listOf("Serum Haptoglobin")),
            b("ldh", "Lactate Dehydrogenase (LDH)", "Iron & Anemia", "2532-0", "U/L", "U/L", 1.0, 0, 121.0, 224.0, 121.0, 224.0, listOf("LDH")),
            b("erythropoietin", "Erythropoietin (EPO)", "Iron & Anemia", "15061-5", "mIU/mL", "IU/L", 1.0, 1, 2.6, 18.5, 2.6, 18.5, listOf("EPO")),
            b("mma", "Methylmalonic Acid (MMA)", "Iron & Anemia", "13964-2", "nmol/L", "nmol/L", 1.0, 0, 0.0, 378.0, 0.0, 378.0, listOf("MMA")),

            // 6. Vitamins & Minerals (18)
            b("vitamin_d_25oh", "25-OH Vitamin D", "Vitamins & Minerals", "1989-3", "ng/mL", "nmol/L", 2.496, 1, 30.0, 100.0, 30.0, 100.0, listOf("Vitamin D", "25-Hydroxyvitamin D", "Calcidiol", "Vit D")),
            b("vitamin_d_125oh", "1,25-Dihydroxy Vitamin D", "Vitamins & Minerals", "1988-5", "pg/mL", "pmol/L", 2.4, 1, 19.9, 79.3, 19.9, 79.3, listOf("Calcitriol")),
            b("vitamin_b12", "Vitamin B12", "Vitamins & Minerals", "2132-9", "pg/mL", "pmol/L", 0.7378, 0, 232.0, 1245.0, 232.0, 1245.0, listOf("B12", "Cobalamin")),
            b("holotranscobalamin", "Active B12 (Holotranscobalamin)", "Vitamins & Minerals", "76270-8", "pmol/L", "pmol/L", 1.0, 0, 35.0, 150.0, 35.0, 150.0, listOf("Active B12")),
            b("folate", "Folate (Vitamin B9)", "Vitamins & Minerals", "2284-8", "ng/mL", "nmol/L", 2.266, 1, 4.0, 20.0, 4.0, 20.0, listOf("Folic Acid", "Serum Folate")),
            b("rbc_folate", "RBC Folate", "Vitamins & Minerals", "2283-0", "ng/mL", "nmol/L", 2.266, 0, 280.0, 791.0, 280.0, 791.0, listOf("Red Cell Folate")),
            b("vitamin_b6", "Vitamin B6 (PLP)", "Vitamins & Minerals", "2998-3", "ng/mL", "nmol/L", 4.046, 1, 5.0, 50.0, 5.0, 50.0, listOf("Pyridoxal Phosphate", "B6")),
            b("vitamin_b1", "Vitamin B1 (Thiamine)", "Vitamins & Minerals", "2995-9", "nmol/L", "nmol/L", 1.0, 0, 70.0, 180.0, 70.0, 180.0, listOf("Thiamine")),
            b("vitamin_a", "Vitamin A (Retinol)", "Vitamins & Minerals", "2923-1", "ug/dL", "umol/L", 0.0349, 1, 32.5, 78.0, 32.5, 78.0, listOf("Retinol")),
            b("vitamin_c", "Vitamin C (Ascorbic Acid)", "Vitamins & Minerals", "1903-4", "mg/dL", "umol/L", 56.78, 2, 0.4, 2.0, 0.4, 2.0, listOf("Ascorbic Acid")),
            b("vitamin_e", "Vitamin E (Alpha-Tocopherol)", "Vitamins & Minerals", "1823-4", "mg/L", "umol/L", 2.322, 1, 5.5, 18.0, 5.5, 18.0, listOf("Alpha Tocopherol")),
            b("magnesium_serum", "Magnesium (Serum)", "Vitamins & Minerals", "19123-9", "mg/dL", "mmol/L", 0.4114, 2, 1.7, 2.2, 1.7, 2.2, listOf("Mg", "Magnesium")),
            b("magnesium_rbc", "Magnesium (RBC)", "Vitamins & Minerals", "2601-3", "mg/dL", "mmol/L", 0.4114, 2, 4.2, 6.8, 4.2, 6.8, listOf("RBC Mg")),
            b("zinc", "Zinc (Serum/Plasma)", "Vitamins & Minerals", "2601-8", "ug/dL", "umol/L", 0.153, 1, 60.0, 120.0, 60.0, 120.0, listOf("Serum Zinc", "Zn")),
            b("copper", "Copper (Serum)", "Vitamins & Minerals", "5631-7", "ug/dL", "umol/L", 0.1574, 1, 70.0, 140.0, 80.0, 155.0, listOf("Serum Copper", "Cu")),
            b("ceruloplasmin", "Ceruloplasmin", "Vitamins & Minerals", "2064-4", "mg/dL", "g/L", 0.01, 1, 18.0, 36.0, 18.0, 45.0, listOf("Serum Ceruloplasmin")),
            b("selenium", "Selenium", "Vitamins & Minerals", "5724-0", "ug/L", "umol/L", 0.01266, 0, 79.0, 326.0, 79.0, 326.0, listOf("Serum Selenium")),
            b("coq10", "Coenzyme Q10", "Vitamins & Minerals", "49505-1", "mg/L", "umol/L", 1.158, 2, 0.45, 1.50, 0.45, 1.50, listOf("CoQ10", "Ubiquinol")),

            // 7. Hormones & Endocrine (18)
            b("cortisol_am", "Cortisol (Morning AM)", "Hormones", "2143-6", "ug/dL", "nmol/L", 27.59, 1, 6.2, 19.4, 6.2, 19.4, listOf("AM Cortisol", "Serum Cortisol")),
            b("acth", "ACTH", "Hormones", "2141-0", "pg/mL", "pmol/L", 0.2202, 1, 7.2, 63.3, 7.2, 63.3, listOf("Adrenocorticotropic Hormone")),
            b("testosterone_total", "Testosterone (Total)", "Hormones", "2986-8", "ng/dL", "nmol/L", 0.03467, 1, 264.0, 916.0, 15.0, 70.0, listOf("Total Testosterone", "Total T")),
            b("testosterone_free", "Testosterone (Free)", "Hormones", "2991-8", "pg/mL", "pmol/L", 3.467, 1, 8.7, 25.1, 0.2, 5.0, listOf("Free Testosterone", "Free T")),
            b("shbg", "SHBG", "Hormones", "13967-5", "nmol/L", "nmol/L", 1.0, 1, 16.5, 55.9, 24.6, 122.0, listOf("Sex Hormone Binding Globulin")),
            b("estradiol", "Estradiol (E2)", "Hormones", "2243-4", "pg/mL", "pmol/L", 3.671, 1, 10.0, 40.0, 15.0, 350.0, listOf("E2", "Oestradiol")),
            b("progesterone", "Progesterone", "Hormones", "2839-9", "ng/mL", "nmol/L", 3.18, 2, 0.1, 0.8, 0.2, 25.0, listOf("P4")),
            b("dhea_s", "DHEA-Sulfate (DHEA-S)", "Hormones", "2191-5", "ug/dL", "umol/L", 0.02714, 1, 102.0, 416.0, 60.0, 340.0, listOf("DHEA-S", "DHEAS")),
            b("lh", "Luteinizing Hormone (LH)", "Hormones", "10501-5", "mIU/mL", "IU/L", 1.0, 1, 1.7, 8.6, 1.9, 12.5, listOf("LH")),
            b("fsh", "Follicle Stimulating Hormone (FSH)", "Hormones", "15067-2", "mIU/mL", "IU/L", 1.0, 1, 1.5, 12.4, 2.5, 10.2, listOf("FSH")),
            b("prolactin", "Prolactin", "Hormones", "2842-3", "ng/mL", "ug/L", 1.0, 1, 4.0, 15.2, 4.8, 23.3, listOf("PRL")),
            b("igf1", "IGF-1 (Somatomedin C)", "Hormones", "2484-4", "ng/mL", "nmol/L", 0.131, 0, 88.0, 246.0, 88.0, 246.0, listOf("IGF-1")),
            b("pth", "Parathyroid Hormone (PTH Intact)", "Hormones", "2731-8", "pg/mL", "pmol/L", 0.106, 1, 15.0, 65.0, 15.0, 65.0, listOf("PTH", "Intact PTH")),
            b("aldosterone", "Aldosterone", "Hormones", "1763-2", "ng/dL", "pmol/L", 27.74, 1, 0.0, 30.0, 0.0, 30.0, listOf("Serum Aldosterone")),
            b("renin_activity", "Plasma Renin Activity", "Hormones", "2915-7", "ng/mL/hr", "ug/L/hr", 1.0, 2, 0.25, 5.82, 0.25, 5.82, listOf("PRA", "Renin")),
            b("amh", "Anti-Mullerian Hormone (AMH)", "Hormones", "83104-0", "ng/mL", "pmol/L", 7.14, 2, null, null, 1.0, 4.0, listOf("AMH")),
            b("dht", "Dihydrotestosterone (DHT)", "Hormones", "1848-1", "ng/dL", "nmol/L", 0.0344, 1, 30.0, 85.0, 4.0, 22.0, listOf("DHT")),
            b("pregnenolone", "Pregnenolone", "Hormones", "2838-1", "ng/dL", "nmol/L", 0.0316, 0, 20.0, 150.0, 20.0, 150.0, listOf("Serum Pregnenolone")),

            // 8. Inflammation & Autoimmune (12)
            b("hs_crp", "High-Sensitivity CRP (hs-CRP)", "Inflammation", "30522-7", "mg/L", "mg/L", 1.0, 2, 0.0, 3.0, 0.0, 3.0, listOf("hs-CRP", "hsCRP", "C-Reactive Protein")),
            b("crp_standard", "C-Reactive Protein (Standard)", "Inflammation", "1988-5", "mg/dL", "mg/L", 10.0, 2, 0.0, 0.8, 0.0, 0.8, listOf("CRP")),
            b("esr", "ESR (Sedimentation Rate)", "Inflammation", "4537-7", "mm/hr", "mm/hr", 1.0, 0, 0.0, 15.0, 0.0, 20.0, listOf("ESR", "Sed Rate")),
            b("rheumatoid_factor", "Rheumatoid Factor (RF)", "Inflammation", "11572-5", "IU/mL", "kIU/L", 1.0, 1, 0.0, 14.0, 0.0, 14.0, listOf("RF")),
            b("anti_ccp", "Anti-CCP Antibody", "Inflammation", "32218-0", "U/mL", "U/mL", 1.0, 1, 0.0, 19.9, 0.0, 19.9, listOf("CCP IgG")),
            b("ana_titer", "ANA Screen / Titer", "Inflammation", "29953-7", "titer", "titer", 1.0, 0, null, null, null, null, listOf("ANA", "Antinuclear Antibody")),
            b("complement_c3", "Complement C3", "Inflammation", "4485-9", "mg/dL", "g/L", 0.01, 0, 82.0, 185.0, 82.0, 185.0, listOf("C3")),
            b("complement_c4", "Complement C4", "Inflammation", "4498-2", "mg/dL", "g/L", 0.01, 0, 15.0, 53.0, 15.0, 53.0, listOf("C4")),
            b("ige_total", "Immunoglobulin E (Total IgE)", "Inflammation", "19113-0", "IU/mL", "kIU/L", 1.0, 0, 0.0, 100.0, 0.0, 100.0, listOf("Total IgE")),
            b("iga_total", "Immunoglobulin A (IgA)", "Inflammation", "2458-8", "mg/dL", "g/L", 0.01, 0, 70.0, 400.0, 70.0, 400.0, listOf("Total IgA")),
            b("ttg_iga", "tTG-IgA (Celiac Antibody)", "Inflammation", "31017-7", "U/mL", "U/mL", 1.0, 1, 0.0, 3.9, 0.0, 3.9, listOf("Tissue Transglutaminase IgA")),
            b("fecal_calprotectin", "Fecal Calprotectin", "Inflammation", "38445-3", "ug/g", "mg/kg", 1.0, 0, 0.0, 50.0, 0.0, 50.0, listOf("Calprotectin")),

            // 9. Renal & Electrolytes (10)
            b("creatinine", "Creatinine (Serum)", "Renal", "2160-0", "mg/dL", "umol/L", 88.4, 2, 0.74, 1.35, 0.59, 1.04, listOf("Cr", "Serum Creatinine")),
            b("egfr", "eGFR (CKD-EPI)", "Renal", "98979-8", "mL/min/1.73m2", "mL/min/1.73m2", 1.0, 0, 60.0, 130.0, 60.0, 130.0, listOf("GFR", "Estimated GFR")),
            b("bun", "BUN (Blood Urea Nitrogen)", "Renal", "3094-0", "mg/dL", "mmol/L", 0.357, 1, 7.0, 20.0, 7.0, 20.0, listOf("Urea Nitrogen", "Urea")),
            b("bun_cr_ratio", "BUN / Creatinine Ratio", "Renal", "3097-3", "ratio", "ratio", 1.0, 1, 10.0, 20.0, 10.0, 20.0, listOf("BUN/Cr")),
            b("cystatin_c", "Cystatin C", "Renal", "33863-2", "mg/L", "mg/L", 1.0, 2, 0.61, 0.95, 0.53, 0.95, listOf("CysC")),
            b("sodium", "Sodium (Na)", "Renal", "2951-2", "mEq/L", "mmol/L", 1.0, 0, 136.0, 145.0, 136.0, 145.0, listOf("Na", "Serum Sodium")),
            b("potassium", "Potassium (K)", "Renal", "2823-3", "mEq/L", "mmol/L", 1.0, 1, 3.5, 5.1, 3.5, 5.1, listOf("K", "Serum Potassium")),
            b("chloride", "Chloride (Cl)", "Renal", "2075-0", "mEq/L", "mmol/L", 1.0, 0, 98.0, 107.0, 98.0, 107.0, listOf("Cl", "Serum Chloride")),
            b("urine_acr", "Urine Albumin/Creatinine Ratio (uACR)", "Renal", "14959-1", "mg/g", "mg/mmol", 0.113, 1, 0.0, 30.0, 0.0, 30.0, listOf("uACR", "Microalbumin Ratio")),
            b("osmolality_serum", "Serum Osmolality", "Renal", "2692-2", "mOsm/kg", "mmol/kg", 1.0, 0, 275.0, 295.0, 275.0, 295.0, listOf("Osmolality")),

            // 10. Hepatic & Pancreatic (10)
            b("alt", "ALT (Alanine Aminotransferase)", "Hepatic", "1742-6", "U/L", "U/L", 1.0, 0, 7.0, 44.0, 7.0, 33.0, listOf("SGPT", "ALT")),
            b("ast", "AST (Aspartate Aminotransferase)", "Hepatic", "1920-8", "U/L", "U/L", 1.0, 0, 10.0, 40.0, 9.0, 32.0, listOf("SGOT", "AST")),
            b("alk_phos", "Alkaline Phosphatase (ALP)", "Hepatic", "6768-6", "U/L", "U/L", 1.0, 0, 40.0, 129.0, 35.0, 104.0, listOf("ALP", "Alk Phos")),
            b("ggt", "GGT (Gamma-Glutamyl Transferase)", "Hepatic", "2324-2", "U/L", "U/L", 1.0, 0, 8.0, 61.0, 5.0, 36.0, listOf("GGT", "Gamma GT")),
            b("bilirubin_total", "Bilirubin (Total)", "Hepatic", "1975-2", "mg/dL", "umol/L", 17.104, 2, 0.1, 1.2, 0.1, 1.2, listOf("Total Bilirubin", "TBil")),
            b("bilirubin_direct", "Bilirubin (Direct / Conjugated)", "Hepatic", "1968-7", "mg/dL", "umol/L", 17.104, 2, 0.0, 0.3, 0.0, 0.3, listOf("Direct Bilirubin", "DBil")),
            b("bilirubin_indirect", "Bilirubin (Indirect)", "Hepatic", "1971-1", "mg/dL", "umol/L", 17.104, 2, 0.1, 0.9, 0.1, 0.9, listOf("Indirect Bilirubin")),
            b("lipase", "Lipase", "Hepatic", "3040-3", "U/L", "U/L", 1.0, 0, 13.0, 60.0, 13.0, 60.0, listOf("Serum Lipase")),
            b("amylase", "Amylase", "Hepatic", "1798-8", "U/L", "U/L", 1.0, 0, 28.0, 100.0, 28.0, 100.0, listOf("Serum Amylase")),
            b("ammonia", "Ammonia (Plasma)", "Hepatic", "16362-6", "ug/dL", "umol/L", 0.5872, 1, 15.0, 45.0, 15.0, 45.0, listOf("NH3")),

            // 11. Urinalysis (9)
            b("urine_ph", "Urine pH", "Urinalysis", "5803-2", "pH", "pH", 1.0, 1, 5.0, 8.0, 5.0, 8.0, listOf("UA pH")),
            b("urine_sg", "Urine Specific Gravity", "Urinalysis", "5811-5", "SG", "SG", 1.0, 3, 1.005, 1.030, 1.005, 1.030, listOf("Specific Gravity")),
            b("urine_protein", "Urine Protein (Qual)", "Urinalysis", "5804-0", "qual", "qual", 1.0, 0, null, null, null, null, listOf("UA Protein")),
            b("urine_glucose", "Urine Glucose (Qual)", "Urinalysis", "5792-7", "qual", "qual", 1.0, 0, null, null, null, null, listOf("UA Glucose")),
            b("urine_ketones", "Urine Ketones (Qual)", "Urinalysis", "5797-6", "qual", "qual", 1.0, 0, null, null, null, null, listOf("UA Ketones")),
            b("urine_blood", "Urine Blood (Occult)", "Urinalysis", "5794-3", "qual", "qual", 1.0, 0, null, null, null, null, listOf("UA Blood")),
            b("urine_leukocytes", "Urine Leukocyte Esterase", "Urinalysis", "5799-2", "qual", "qual", 1.0, 0, null, null, null, null, listOf("Leukocyte Esterase")),
            b("urine_nitrite", "Urine Nitrite", "Urinalysis", "5802-4", "qual", "qual", 1.0, 0, null, null, null, null, listOf("Nitrites")),
            b("urine_urobilinogen", "Urine Urobilinogen", "Urinalysis", "5818-0", "mg/dL", "umol/L", 16.9, 1, 0.1, 1.0, 0.1, 1.0, listOf("Urobilinogen")),

            // 12. Coagulation & Specialty Markers (10)
            b("pt", "Prothrombin Time (PT)", "Coagulation & Specialty", "5902-2", "sec", "sec", 1.0, 1, 9.4, 12.5, 9.4, 12.5, listOf("PT")),
            b("inr", "INR", "Coagulation & Specialty", "6301-6", "INR", "INR", 1.0, 2, 0.8, 1.2, 0.8, 1.2, listOf("PT/INR")),
            b("aptt", "aPTT", "Coagulation & Specialty", "3173-2", "sec", "sec", 1.0, 1, 25.0, 36.5, 25.0, 36.5, listOf("PTT", "Activated Partial Thromboplastin Time")),
            b("fibrinogen", "Fibrinogen", "Coagulation & Specialty", "3255-7", "mg/dL", "g/L", 0.01, 0, 200.0, 400.0, 200.0, 400.0, listOf("Factor I")),
            b("d_dimer", "D-Dimer (FEU)", "Coagulation & Specialty", "48065-7", "ug/mL", "mg/L", 1.0, 2, 0.0, 0.50, 0.0, 0.50, listOf("D-Dimer")),
            b("psa_total", "PSA (Total)", "Coagulation & Specialty", "2857-1", "ng/mL", "ug/L", 1.0, 2, 0.0, 4.0, null, null, listOf("Prostate Specific Antigen")),
            b("cea", "CEA (Carcinoembryonic Antigen)", "Coagulation & Specialty", "2039-6", "ng/mL", "ug/L", 1.0, 1, 0.0, 3.0, 0.0, 3.0, listOf("CEA")),
            b("ca_125", "CA-125", "Coagulation & Specialty", "10334-1", "U/mL", "kU/L", 1.0, 1, null, null, 0.0, 35.0, listOf("CA 125")),
            b("creatine_kinase", "Creatine Kinase (CK / CPK)", "Coagulation & Specialty", "2157-6", "U/L", "U/L", 1.0, 0, 39.0, 308.0, 26.0, 192.0, listOf("CK", "CPK")),
            b("lead_blood", "Blood Lead Level", "Coagulation & Specialty", "5671-3", "ug/dL", "umol/L", 0.0483, 1, 0.0, 3.5, 0.0, 3.5, listOf("Lead", "Pb"))
        )
    }

    val categories: List<String> = listOf(
        "CBC",
        "Metabolic",
        "Lipids",
        "Thyroid",
        "Iron & Anemia",
        "Vitamins & Minerals",
        "Hormones",
        "Inflammation",
        "Renal",
        "Hepatic",
        "Urinalysis",
        "Coagulation & Specialty"
    )
}
