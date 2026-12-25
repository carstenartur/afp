parser grammar ModcaParser;

tokens { BDT, EDT, BPG, EPG, BNG, ENG, BCP, CPD, CPC, CPI, ECP, BRG, ERG, BRS, ERS, BAG, EAG, BPT, EPT, BIM, EIM, BOG, EOG, PTX, IPD, IOB, PGD, PTD, MCF, OBD, OBP, MIO, IDD, OTHER }

// Initial structural subset, not a complete MO:DCA conformance grammar.
stream : resourceGroup* document* EOF ;
document : BDT (page | pageGroup | OTHER)* EDT ;
pageGroup : BNG (page | pageGroup | OTHER)* ENG ;
page : BPG activeEnvironment? (image | text | IOB | OTHER)* EPG ;
activeEnvironment : BAG (PGD | PTD | MCF | OTHER)* EAG ;
text : BPT PTX* EPT ;
image : BIM objectEnvironment? IPD* EIM ;
objectEnvironment : BOG (OBD | OBP | MIO | IDD)* EOG ;
resourceGroup : BRG resource* ERG ;
resource : BRS image ERS ;

// Standalone FOCA entry points; document embedding remains unsupported.
codePageFields : CPC CPI+ EOF ;
codePageResource : BCP CPD CPC CPI+ ECP EOF ;
