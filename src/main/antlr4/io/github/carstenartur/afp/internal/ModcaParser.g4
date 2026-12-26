parser grammar ModcaParser;

tokens { BDT, EDT, BPG, EPG, BNG, ENG, BCP, CPD, CPC, CPI, ECP, BRG, ERG, BRS, ERS, BFN, FND, FNC, FNM, FNO, FNP, FNI, FNN, FNG, EFN, BCF, CFC, CFI, ECF, BAG, EAG, BPT, EPT, BIM, EIM, BOG, EOG, PTX, IPD, IOB, PGD, PTD, MCF, MDR, BOC, OCD, EOC, OBD, OBP, MIO, IDD, OTHER }

// Initial structural subset, not a complete MO:DCA conformance grammar.
stream : resourceGroup* document* EOF ;
// Indexed readers have already validated the enclosing document.
singlePage : page EOF ;
document : BDT (page | pageGroup | OTHER)* EDT ;
pageGroup : BNG (page | pageGroup | OTHER)* ENG ;
page : BPG activeEnvironment? (image | text | IOB | OTHER)* EPG ;
activeEnvironment : BAG (PGD | PTD | MCF | MDR | OTHER)* EAG ;
text : BPT PTX* EPT ;
image : BIM objectEnvironment? IPD* EIM ;
objectEnvironment : BOG (OBD | OBP | MIO | IDD)* EOG ;
resourceGroup : BRG resource* ERG ;
resource : BRS (image | codePage | fontSet | codedFont | BOC OCD+ EOC) ERS ;
fontSet : BFN FND FNC FNM? FNO FNP FNI+ FNN* FNG+ EFN ;
codedFont : BCF CFC CFI ECF ;
codePage : BCP CPD CPC CPI+ ECP ;

// Standalone FOCA entry points.
codePageFields : CPC CPI+ EOF ;
codePageResource : codePage EOF ;
