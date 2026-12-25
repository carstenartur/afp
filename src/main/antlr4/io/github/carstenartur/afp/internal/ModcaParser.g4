parser grammar ModcaParser;

tokens { BDT, EDT, BPG, EPG, BNG, ENG, BCP, CPD, CPC, CPI, ECP, OTHER }

// Initial structural subset, not a complete MO:DCA conformance grammar.
stream : document* EOF ;
document : BDT (page | pageGroup | OTHER)* EDT ;
pageGroup : BNG (page | pageGroup | OTHER)* ENG ;
page : BPG OTHER* EPG ;

// Standalone FOCA entry points; document embedding remains unsupported.
codePageFields : CPC CPI+ EOF ;
codePageResource : BCP CPD CPC CPI+ ECP EOF ;
