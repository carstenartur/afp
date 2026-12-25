parser grammar ModcaParser;

tokens { BDT, EDT, BPG, EPG, BNG, ENG, OTHER }

// Initial structural subset, not a complete MO:DCA conformance grammar.
stream : document* EOF ;
document : BDT (page | pageGroup | OTHER)* EDT ;
pageGroup : BNG (page | pageGroup | OTHER)* ENG ;
page : BPG OTHER* EPG ;
