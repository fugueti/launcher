/*
 * Fugueti Launcher, an Android launcher based on Lawnchair.
 * Copyright (C) 2026 Fugueti Launcher contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package app.fugueti.backup

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document

/**
 * Parses the XML files that come from a backup or a Nova export. SharedPreferences and Nova never
 * write a DOCTYPE, so a file with one is refused before parsing: a DTD can declare entities that
 * expand without limit and hang the restore. Android's parser does not support the
 * `disallow-doctype-decl` feature, so the check is done on the text.
 */
object SafeXml {
    fun parse(file: File): Document {
        val text = file.readText()
        require("<!DOCTYPE" !in text && "<!ENTITY" !in text) { "XML with a DTD refused: ${file.name}" }
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(text.byteInputStream())
    }
}
