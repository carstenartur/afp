// SPDX-License-Identifier: MIT
parser grammar ModcaParser;

// References use printed page numbers in these AFP Consortium editions.
// MO:DCA = AFPC-0004-10, Mixed Object Document Content Architecture Reference.
// FOCA = AFPC-0007-06, Font Object Content Architecture Reference.
// Read MO:DCA object figures in chapter 4, field definitions in chapter 5,
// triplets in chapter 6, migration rules in appendix C and Table 53 in
// appendix E. FOCA interchange figures and fields are in chapter 6.
// AfpParser.token maps field IDs (MO:DCA Table 53, pp. 637-640, plus FOCA
// and earlier identifiers). Keep token numbers stable across grammar edits.
tokens {
    BDT, EDT, BPG, EPG, BNG, ENG, BCP, CPD, CPC, CPI, ECP, BRG,
    ERG, BRS, ERS, BFN, FND, FNC, FNM, FNO, FNP, FNI, FNN, FNG,
    EFN, BCF, CFC, CFI, ECF, BAG, EAG, BPT, EPT, BIM, EIM, BOG,
    EOG, PTX, IPD, IOB, PGD, PTD, MCF, MDR, BOC, OCD, EOC, OBD,
    OBP, MIO, IDD, OTHER, BFM, EFM, BDG, EDG, BFG, EFG, FGD, BMM,
    IMM, EMM, MDD, MCC, MMC, PGP, BMO, EMO, MPO, IPO, BBC, EBC,
    MBC, BDD, BDA, BPS, EPS, IPS, MPS, BGR, EGR, GDD, GAD, MGO,
    NOP, MFC, TLE, IID, CDD, PTD1, IOC, CTC, PEC, PMC, BII, BPF,
    BDI, BSG, EII, EPF, EDI, ESG, MMT, MCD, MPT, MPG, MMD, MSU,
    ICP, PPO, IPG, MCF1, MMO, PFC, IEL, LLE, IRD
}

// Read fields in order without speculating across a run of payloads.
// Compatibility alternatives retain earlier streams. Strict validation
// separately checks required fields, scope, ordering and parameter values.

// MO:DCA p. 299 (NOP), FOCA pp. 112-116. Preserve every physical NOP,
// including consecutive ones between two otherwise adjacent fields.
gap : NOP* ;

// Standalone entry points. The caller supplies the enclosing context.
// MO:DCA Fig. 45, p. 107 (image), Fig. 27, pp. 79-80 (indexed page),
// and Figs. 31-32, pp. 88-89 (resource groups and individual resources).
singleImage : image EOF ;
singlePage : page EOF ;
library : (formMap | resourceGroup | resource | segment | overlay | codePage | fontSet | codedFont)+ EOF ;

// MO:DCA Fig. 23 and notes 1-5, p. 76. Also accept unwrapped resource
// files, standalone indexes and empty input for existing reader clients.
stream : (BPF gap (resourceGroup gap)* ((documentIndex gap)? document gap)* EPF
         | resourceGroup* (documentIndex | document)*) EOF ;

// MO:DCA Fig. 25, p. 78. Strict checks include the presence of an IEL.
documentIndex : BDI (IEL | TLE | LLE | NOP)* EDI ;

// MO:DCA Fig. 24, p. 77 and Fig. 28, p. 82. Inline BDG remains a
// compatibility extension. An architected DEG belongs to a form map.
document : BDT (documentItem | environmentGroup)* EDT ;
pageGroup : BNG documentItem* ENG ;
documentItem : page | pageGroup | IMM | NOP | container | mediumMap | regField | extension ;

// MO:DCA Fig. 26, pp. 78-79. Keep REG fields flat so a lone BSG or
// ESG accepted at an old extension point never triggers speculative
// buffering up to the other end. The strict scanner tracks the pairing.
regField : BSG | MDR | MPO | PPO | ESG ;

// MO:DCA Fig. 27, pp. 79-80, especially notes 2-3 on page text.
// A missing AEG or PGD remains readable for compatibility. OBD and
// OBP may individually follow the page descriptor, in that order.
page : BPG gap (activeEnvironment gap)?
       ((image | graphics | IPS | text | IOB | IPO | barcode | container | looseExtension) gap)* EPG ;
activeEnvironment : BAG gap (pageDescriptor | (PTD | MCF | MDR | MPO | MPS | looseExtension) gap)* EAG ;
pageDescriptor : PGD gap (OBD gap)? (OBP gap)? ;

// MO:DCA Figs. 50-51, pp. 111-113. A text object can inherit its page
// or overlay environment or supply a local OEG with its own PTD.
text : BPT gap (textEnvironment gap (metadata gap)*)? (PTX gap)* EPT ;
textEnvironment : BOG gap (PEC gap)? OBD gap OBP gap (MPT gap)?
                  (MCF gap)* (MDR gap)* PTD gap EOG ;

// MO:DCA Fig. 45, p. 107. Retain the reader's abbreviated image and
// partial OEG paths for previously readable printer-specific objects.
image : BIM gap (objectEnvironment gap)? (metadata gap)* (IPD gap)* EIM ;
objectEnvironment : BOG (PEC | OBD | OBP | MIO | MDR | IDD | NOP)* EOG ;

// MO:DCA Fig. 38, p. 98. MBC is optional and BDA can span fields.
barcode : BBC gap BOG gap OBD gap OBP gap (MBC gap)? (MCF gap)* (MDR gap)*
          BDD gap EOG gap (metadata gap)* (BDA gap)* EBC ;

// MO:DCA Fig. 40, p. 101. Retain the short descriptor form without BOG.
graphics : BGR gap (BOG gap (PEC gap)? OBD gap OBP gap (MGO gap)?
                    (MCF gap)* (MDR gap)* GDD gap EOG | OBD gap OBP gap GDD)
           gap (metadata gap)* (GAD gap)* EGR ;

// MO:DCA Figs. 54-55, pp. 116-117. Metadata containers use the
// non-presentation form. Avoid recursive parsing of arbitrary BOC nests.
container : BOC gap (containerEnvironment gap)? (metadata gap)* (OCD gap)* EOC ;
containerEnvironment : BOG gap (PEC gap)? (OBD gap)? (OBP gap)? (MCD gap)?
                       (MDR gap)* (CDD gap)? EOG ;
metadata : BOC gap (OCD gap)* EOC ;

// MO:DCA Figs. 31-32 and application note, pp. 88-89. The BRS/ERS
// envelope is required by the AFP print-file profile, checked in
// ValidationDomains. General readers also support unenveloped objects.
resourceGroup : BRG (resource | resourceObject | NOP)* ERG ;
resource : BRS gap resourceObject gap ERS ;
resourceObject : formMap | overlay | segment | image | codePage | fontSet | codedFont
               | container | graphics | text | barcode | document ;

// FOCA Fig. 53, pp. 114-116. Supported raster character set layout.
fontSet : BFN gap FND gap FNC gap (FNM gap)? FNO gap FNP gap (FNI gap)+ (FNN gap)* (FNG gap)+ EFN ;
// FOCA Fig. 51, pp. 111-112 and Fig. 52, pp. 113-114.
codedFont : BCF gap CFC gap CFI gap ECF ;
codePage : BCP gap CPD gap CPC gap (CPI gap)+ ECP ;
// FOCA CPC p. 134 and CPI p. 140. The bare pair is a reader entry
// point for fragments without a BCP/ECP envelope.
codePageFields : CPC CPI+ EOF ;
codePageResource : codePage EOF ;

// MO:DCA Fig. 33, p. 91 and Fig. 34, p. 92. A DEG can supply the
// PGP and MDD inherited by medium maps. Keep the inline subset separate.
formMap : BFM gap (formEnvironment gap)? (metadata gap)* (mediumMap gap)+ EFM ;
formEnvironment : BDG gap (PFC gap)* (PEC gap)* (MMO gap)? (MSU gap)?
                  (PGP gap)? (MDD gap)? (MFC gap)* (MDR gap)* EDG ;
environmentGroup : BDG (PGP | MDD | NOP | looseExtension)* EDG ;

// MO:DCA Fig. 36, pp. 95-96 and note 4. The BFG/FGD/EFG variant
// uses obsolete fields documented on pp. 554-555. Older jobs can
// also place mapping options after the modification controls.
mediumMap : BMM gap (metadata gap)* (mediumControls | BFG gap (FGD gap)? mediumControls EFG gap) EMM ;
mediumControls : ((MMO | MPO | MMT | MMD | MDR) gap)* (PGP gap)? (MDD gap)?
                 MCC gap (MMC gap)* ((mediumOption | PMC | PEC) gap)* ;
mediumOption : MFC | MMT | MMD | MSU | MMO ;

// MO:DCA Fig. 29, pp. 85-86. Overlay mappings exclude MPG and MPO.
overlay : BMO gap BAG gap (PEC gap)? ((MDR | MCF | MCF1 | MPS) gap)* pageDescriptor (PTD gap)? EAG
          (text | graphics | IPS | image | IOB | barcode | container | LLE | TLE | legacyImageField | NOP)* EMO ;

// MO:DCA Fig. 30, p. 87. Coexistence segments are described on p. 594.
segment : BPS (graphics | image | barcode | NOP | looseExtension)* EPS ;

// MO:DCA Table 53, pp. 637-640. IDs once delivered as OTHER retain
// their old extension points. Recognition alone grants no strict scope.
looseExtension : BSG | ESG | PPO | extension ;
extension : OTHER | TLE | LLE | BPF | EPF | BDI | EDI | IEL
          | mediumOption | legacyImageField | IPG | CDD | MCD | MPT | MPG
          | PTD1 | MCF1 | CTC | PEC | PMC | PFC ;

// MO:DCA Figs. 104-105, pp. 596-597. Preserve individual IM fields
// for migration streams, including both simple and celled image data.
legacyImageField : BII | EII | IID | IOC | ICP | IRD ;
