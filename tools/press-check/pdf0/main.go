// SPDX-License-Identifier: MIT

// Command afp-pdf0 checks local print PDFs against pdf0's implemented rules.
package main

import (
	"fmt"
	"os"

	"github.com/mgilbir/pdf0"
	"github.com/mgilbir/pdf0/pdfx"
)

func report[T pdf0.Violation](profile string, findings []T) bool {
	fmt.Printf("%s findings: %d\n", profile, len(findings))
	const maxDetails = 25
	for i, finding := range findings {
		if i == maxDetails {
			fmt.Printf("  %d additional findings omitted\n", len(findings)-i)
			break
		}
		fmt.Printf("  %q\n", finding.Error())
	}
	return len(findings) == 0
}

func check(path string, variable bool) (bool, error) {
	input, err := os.Open(path)
	if err != nil {
		return false, err
	}
	defer input.Close()
	info, err := input.Stat()
	if err != nil {
		return false, err
	}
	if !info.Mode().IsRegular() {
		return false, fmt.Errorf("expected a regular file")
	}
	doc, err := pdf0.Read(input, info.Size())
	if err != nil {
		return false, err
	}
	if variable {
		return report("PDF/VT-1 (includes PDF/X-4 and DPart)", pdf0.ValidatePDFVT(doc)), nil
	}
	return report("PDF/X-4", pdf0.ValidatePDFX(doc, pdfx.PDFX4)), nil
}

func main() {
	if len(os.Args) < 3 || (os.Args[1] != "x4" && os.Args[1] != "vt1") {
		fmt.Fprintln(os.Stderr, "usage: afp-pdf0 x4|vt1 file.pdf [...]")
		os.Exit(2)
	}
	status := 0
	for _, path := range os.Args[2:] {
		fmt.Printf("%q\n", path)
		ok, err := check(path, os.Args[1] == "vt1")
		if err != nil {
			fmt.Fprintf(os.Stderr, "  cannot check %q: %q\n", path, err.Error())
			status = 2
		} else if !ok && status == 0 {
			status = 1
		}
	}
	os.Exit(status)
}
