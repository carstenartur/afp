from pathlib import Path
import subprocess, hashlib, json, urllib.request
out = Path('target/cases')
out.mkdir(parents=True,exist_ok=True)
def get(url,limit):
    with urllib.request.urlopen(url,timeout=20) as stream:
        data=stream.read(limit+1)
    if len(data)>limit: raise ValueError("size")
    return data
pinned={'afplib':('yan74/afplib','770eec9e745199cee5c69fddfaae595defa9e59f'),
        'fop':('apache/xmlgraphics-fop','4029fff9b470f11e8b7b9ee3dedb28888bf261f8'),
        'parseafp':('audreyt/parse-afp','591fe04f209a2c3bb8a367e4f856043a443b9373')}
cases={
 "afplib_ende": [
  "org.afplib.samples/testdata/ende.afp",
  368655,
  "159024be1a97401890a2d68c29c9393238a3a7c750879dacb076ab0f0858a2fb"
 ],
 "afplib_start": [
  "org.afplib.samples/testdata/start.afp",
  368661,
  "dd32a736fb504ed4535bb074c92d1be1194dc1fd43c867c0a499820cf7ebc8e4"
 ],
 "afplib_C0X00006": [
  "org.afplib/testdata/C0X00006.afp",
  151928,
  "0c46cccbee85700a560beb58f699507416580d8f8403ca13a2155b99e707ec02"
 ],
 "afplib_IPDSpan": [
  "org.afplib/testdata/IPDSpan.afp",
  5239,
  "b88188e1c35913410fc0c24cc94bf523e7731e3c53ecc7eca04819e602bfe9c5"
 ],
 "afplib_asciiAndEbcdicComment": [
  "org.afplib/testdata/asciiAndEbcdicComment.afp",
  207,
  "ad93748ad941dafac7d9ec790ae474d5be4a04a527a0f2cacd20521f7bdd874d"
 ],
 "afplib_asciiComment": [
  "org.afplib/testdata/asciiComment.afp",
  50,
  "215c0870ab0962db8be8d7c0a68d7f244dd52f7d9c3348606c1141a8f95771af"
 ],
 "afplib_bim": [
  "org.afplib/testdata/bim.afp",
  260651,
  "ef9e2670e934a18e72c66ad0dd7860e02f964688f32a527d8becae0540c078d0"
 ],
 "afplib_cs": [
  "org.afplib/testdata/cs.afp",
  425,
  "a6216f57a44797a41d90060e440c53535ab43c0969bc398f592118d551769698"
 ],
 "afplib_fnirg10": [
  "org.afplib/testdata/fnirg10.afp",
  57609,
  "6d75ead823d9431f81ef2f5e9ec5207f81bc9e77d237f6413eba1ed227ccae7b"
 ],
 "afplib_hello": [
  "HelloWorld/hello.afp",
  61,
  "891661c081688ea7bdd1fead625c689eeccbc1dba7a9986a9dd8d421577141be"
 ],
 "afplib_repeatingGroupVariableLength": [
  "org.afplib/testdata/repeatingGroupVariableLength.afp",
  369,
  "1a00093f68f2253130fe22bd163fae6c076f94fba19016cfaf34671d4bf10aef"
 ],
 "afplib_unknownSF": [
  "org.afplib/testdata/unknownSF.afp",
  359,
  "dcee32cb74ee435e163b3811d9733161e9a48569036a87ab15cc36fd46f9d5d5"
 ],
 "fop_F1SAMPLE": [
  "fop/test/resources/afp/F1SAMPLE.afp",
  834,
  "5db6103b5069042ba7b6f600edd79b39a814e824ebb0050890c5aa13468c91e3"
 ],
 "fop_expected_named_resource": [
  "fop-core/src/test/resources/org/apache/fop/afp/expected_named_resource.afp",
  21494,
  "c3764891087d0a90e20923f06276adb59ae1784b4b4d6a2edb3a5695c46f7790"
 ],
 "fop_expected_resource": [
  "fop-core/src/test/resources/org/apache/fop/afp/expected_resource.afp",
  21511,
  "fcf7a52c5f859e4b17a1daf9ebc38663d8304f885d26e6c87040fea66c42dff3"
 ],
 "fop_resource_any_name": [
  "fop-core/src/test/resources/org/apache/fop/afp/resource_any_name.afp",
  15613,
  "7646e1017f86f8995064c423fcc76211495e2010d6fb79e44d3d1a0cb2d1254e"
 ],
 "fop_resource_name_match": [
  "fop-core/src/test/resources/org/apache/fop/afp/resource_name_match.afp",
  15619,
  "d4436177781faeb9fd1c86726c49b88d1b3259ccb0c677a86d3db0290717ce64"
 ],
 "fop_resource_name_mismatch": [
  "fop-core/src/test/resources/org/apache/fop/afp/resource_name_mismatch.afp",
  15617,
  "8f09413744952b5cb77397eb859bfb41440462369d987bbd00a0ed75224ce356"
 ],
 "fop_resource_no_end_name": [
  "fop-core/src/test/resources/org/apache/fop/afp/resource_no_end_name.afp",
  15611,
  "224fc4e32e09395a3723c59c5b799a822ef0e6ade4e41cfde868078344fbfaaf"
 ],
 "parseafp_in": [
  "t/in.afp",
  752,
  "5344071119622fbe161834e611a1da240102f5e77e62a1445cddc0143ca448fc"
 ]
}
for name,(path,size,sha) in cases.items():
    repo,revision=pinned[name.split('_')[0]]
    data=get(f'https://raw.githubusercontent.com/{repo}/{revision}/{path}',size)
    if len(data)!=size or hashlib.sha256(data).hexdigest()!=sha: raise ValueError(name)
    (out/(name+'.afp')).write_bytes(data)
print('Verified',len(cases),'originals')
