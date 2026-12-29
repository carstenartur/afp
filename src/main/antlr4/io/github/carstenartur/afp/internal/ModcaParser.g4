parser grammar ModcaParser;

tokens { BDT, EDT, BPG, EPG, BNG, ENG, BCP, CPD, CPC, CPI, ECP, BRG, ERG, BRS, ERS, BFN, FND, FNC, FNM, FNO, FNP, FNI, FNN, FNG, EFN, BCF, CFC, CFI, ECF, BAG, EAG, BPT, EPT, BIM, EIM, BOG, EOG, PTX, IPD, IOB, PGD, PTD, MCF, MDR, BOC, OCD, EOC, OBD, OBP, MIO, IDD, OTHER, BFM, EFM, BDG, EDG, BFG, EFG, FGD, BMM, IMM, EMM, MDD, MCC, MMC, PGP, BMO, EMO, MPO, IPO, BBC, EBC, MBC, BDD, BDA, BPS, EPS, IPS, MPS, BGR, EGR, GDD, GAD, MGO, NOP }

// Initial structural subset, not a complete MO:DCA conformance grammar.
singleImage : image EOF ;
library : (formMap | resourceGroup | resource | segment | overlay | codePage | fontSet | codedFont)+ EOF ;
stream : resourceGroup* document* EOF ;
// Indexed readers have already validated the enclosing document.
singlePage : page EOF ;
document : BDT (page | pageGroup | IMM | NOP | OTHER)* EDT ;
pageGroup : BNG (page | pageGroup | IMM | NOP | OTHER)* ENG ;
page : BPG activeEnvironment? (image | graphics | IPS | text | IOB | IPO | barcode | NOP | OTHER)* EPG ;
activeEnvironment : BAG (PGD | PTD | MCF | MDR | MPO | MPS | NOP | OTHER)* EAG ;
text : BPT PTX* EPT ;
image : BIM objectEnvironment? IPD* EIM ;
objectEnvironment : BOG (OBD | OBP | MIO | IDD)* EOG ;
resourceGroup : BRG resource* ERG ;
resource : BRS (formMap | overlay | segment | BPS EPS | image | codePage | fontSet | codedFont | BOC OCD+ EOC) ERS ;
fontSet : BFN NOP* FND FNC FNM? FNO FNP FNI+ FNN* FNG+ EFN ;
codedFont : BCF CFC CFI ECF ;
codePage : BCP NOP* CPD CPC CPI+ ECP ;

// Standalone FOCA entry points.
codePageFields : CPC CPI+ EOF ;
codePageResource : codePage EOF ;

formMap : BFM (BDG PGP MDD EDG)? (BMM (mediumControls | BFG FGD? mediumControls EFG) EMM)+ EFM ;
mediumControls : PGP MDD MCC MMC+ ;
overlay : BMO BAG (MDR | MCF | MPS)* PGD PTD EAG (text | graphics | IPS | image | IOB | barcode)* EMO ;
barcode : BBC BOG OBD OBP MBC BDD EOG BDA EBC ;

segment : BPS (graphics | image | barcode | NOP | OTHER)+ EPS ;
graphics : BGR (BOG OBD OBP MGO? GDD EOG | OBD OBP GDD) GAD+ EGR ;
